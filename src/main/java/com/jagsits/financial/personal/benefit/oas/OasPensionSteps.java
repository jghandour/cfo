package com.jagsits.financial.personal.benefit.oas;

import static com.jagsits.financial.common.Money.MC;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.AgreementPeriod;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.ByYear;
import com.jagsits.financial.common.reference.IndexedByQuarter;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * A start's steps beside its residence, suspensions and entitlement (Residence, Suspensions, Entitlement,
 * Totalization): the approval, the residence it reads, each month's amount (s. 7, 7.1, Regulations s. 7, 8) and the
 * recovery tax (ITA s. 180.2); DefaultOasCalculator orders them.
 */
@RequiredArgsConstructor
final class OasPensionSteps {

    private static final BigDecimal FOUR = BigDecimal.valueOf(4);
    static final YearMonth NEVER = YearMonth.of(Year.MAX_VALUE, 12);
    private static final int MONTHS = 12;

    private final IndexedByQuarter<OasTables> indexed;
    private final QuarterlyPension pension;
    private final PersonalTaxRules taxRules;
    private final Undated<OasAgreements> agreements;

    /**
     * The first year the OAS has tables for: what the response shows begins with it, as a pension first paid earlier is
     * worked from the Act's terms (the residence, the deferral) and its earlier years' figures aren't stored.
     */
    Year firstStoredYear() {
        return indexed.published().years().stream()
                .min(Comparator.naturalOrder())
                .orElseThrow();
    }

    /**
     * The first month the OAS has a full pension published for: the first stored table's earliest quarter (its
     * earlierQuarters reach back to the July before its year, the payment period it belongs to).
     */
    YearMonth firstStoredMonth() {
        var first = tables(firstStoredYear());
        return first.getEarlierQuarters().stream()
                .map(OasTables.Quarter::getQuarter)
                .min(Comparator.naturalOrder())
                .orElse(first.getQuarter());
    }

    /** s. 8(1). */
    static YearMonth firstPaymentAt(LocalDate birth, int age) {
        return YearMonth.from(birth.plusYears(age)).plusMonths(1);
    }

    /**
     * With the periods of the agreements, on the terms of each in force on the version's day (approval's, or a later
     * version's): one applies to the pensions it makes payable.
     */
    OasResidence residence(OasEstimateRequest request, Year year, LocalDate approval, LocalDate version) {
        var birth = request.getBirthDate();
        int monthsAt65 = request.getResidencyYears() * MONTHS + request.getResidencyMonths();
        LocalDate at65 = birth.plusYears(tables(year).getEarliestAge());
        LocalDate residenceEnds = PeriodAbroad.findCeasedToResideIn(request.getPeriodsAbroad(), at65)
                .orElse(at65);
        var nonResidence = request.getPeriodsAbroad().stream()
                .filter(p -> p.getType() == PeriodAbroad.Type.CEASED_TO_RESIDE)
                .toList();
        return OasResidence.builder()
                .birthDate(birth)
                .monthsAt65(monthsAt65)
                .onJuly1977(request.findStatusOnJuly1977().orElse(null))
                .residentSince(request.findResidentInCanadaSince()
                        .orElseGet(() -> Residence.began(monthsAt65, residenceEnds, nonResidence)))
                .presenceBeforeResidenceMonths(request.getPresenceBeforeResidenceMonths())
                .monthsBefore1952(request.getResidencyMonthsBefore1952())
                .nonResidence(nonResidence)
                .absences(request.getPeriodsAbroad().stream()
                        .filter(p -> p.getType() == PeriodAbroad.Type.ABSENT)
                        .toList())
                .stays(OasResidence.stays(at65, nonResidence))
                .credits(request.getAgreementPeriods().stream()
                        .flatMap(period ->
                                agreements.file().findAgreement(period.getCountry(), version, approval).stream()
                                        .map(agreement -> OasResidence.Credit.builder()
                                                .agreement(agreement)
                                                .period(period)
                                                .build()))
                        .toList())
                .build();
    }

    /**
     * The days the request's agreements' later versions took effect on, after approval, each one a pension approved
     * before keeps (SI/97-111 Art. 8(3)) and is read under from then.
     */
    List<LocalDate> laterVersions(OasEstimateRequest request, LocalDate approval) {
        if (request.getAgreementPeriods().isEmpty()) {
            return List.of();
        }
        var countries = request.getAgreementPeriods().stream()
                .map(AgreementPeriod::getCountry)
                .distinct()
                .toList();
        return agreements.file().laterVersions(countries, approval).stream()
                .filter(day -> countries.stream()
                        .anyMatch(country -> agreements
                                .file()
                                .findAgreement(country, day, approval)
                                .filter(OasAgreements.Agreement::isKeepsEarlierPension)
                                .isPresent()))
                .toList();
    }

    int monthsAfter65(LocalDate birth, Year year, YearMonth firstPayment) {
        return (int) firstPaymentAt(birth, tables(year).getEarliestAge()).until(firstPayment, ChronoUnit.MONTHS);
    }

    /**
     * The day of the month one was born in the month before the first payment (a shorter month's last): their age then
     * is the start's.
     */
    static LocalDate approval(OasTables tables, LocalDate birth, int monthsAfter65) {
        return birth.plusMonths(tables.getEarliestAge() * (long) MONTHS + Math.max(0, monthsAfter65));
    }

    /**
     * Each month paid: nominal, its own amounts; real, the reference quarter's.
     */
    Payments payments(
            LocalDate birth, PaidMonths paid, Function<YearMonth, OasEntitlement> entitlement, InflationIndex prices) {
        YearMonth attains75 = attains75(birth);
        var reference = tables(referenceYear());
        WorkingMoney referenceProduct = pension.publishedProduct(reference, reference.getQuarter());
        return Payments.builder()
                .nominal(month ->
                        paid.pays(month) ? monthlyPension(month, birth, entitlement.apply(month), prices) : Money.ZERO)
                .real(month -> paid.pays(month)
                        ? pensionFor(reference, referenceProduct, month.isAfter(attains75), entitlement.apply(month))
                        : Money.ZERO)
                .build();
    }

    YearMonth attains75(LocalDate birth) {
        return YearMonth.from(birth.plusYears(tables(referenceYear()).getOlderAge()));
    }

    static int startAge(LocalDate birth, YearMonth firstPayment) {
        return (int) ChronoUnit.YEARS.between(YearMonth.from(birth), firstPayment.minusMonths(1));
    }

    static Year firstFullYear(YearMonth firstPayment) {
        Year year = Year.from(firstPayment);
        return firstPayment.getMonthValue() == 1 ? year : year.plusYears(1);
    }

    /** s. 7.1(1), (2): the deferral increase rate for each month deferred. */
    Rate deferralIncrease(OasEntitlement entitlement) {
        if (!entitlement.payable() || entitlement.residencyYears() <= 0 || entitlement.deferredMonths() <= 0) {
            return Rate.ZERO;
        }
        return Rate.of(tables(referenceYear())
                .getDeferralIncreasePerMonthRate()
                .value()
                .multiply(BigDecimal.valueOf(entitlement.deferredMonths())));
    }

    static OasCalculator.Amounts amounts(
            Function<YearMonth, Money> paid, YearMonth firstPayment, YearMonth from75, OasAmounts year) {
        return OasCalculator.Amounts.builder()
                .monthly(paid.apply(firstPayment))
                .monthlyFrom75(paid.apply(from75))
                .annual(year)
                .build();
    }

    /** ITA s. 117.1. */
    OasAmounts nominalYear(Function<YearMonth, Money> paid, Year year, Money otherNetIncome, InflationIndex prices) {
        Money pension = paidIn(paid, year);
        Money recovery = taxRules.oasRecoveryTax(
                year,
                prices,
                otherNetIncome
                        .times(yearIndex(year, prices))
                        .plus(pension.toWorking())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP),
                pension);
        return OasAmounts.builder().gross(pension).recovery(recovery).build();
    }

    OasAmounts realYear(Function<YearMonth, Money> paid, Year year, Money otherNetIncome) {
        Money pension = paidIn(paid, year);
        Year reference = referenceYear();
        Money recovery = taxRules.oasRecoveryTax(
                reference, InflationIndex.of(reference, Rate.ZERO), otherNetIncome.plus(pension), pension);
        return OasAmounts.builder().gross(pension).recovery(recovery).build();
    }

    private static Money paidIn(Function<YearMonth, Money> paid, Year year) {
        Money total = Money.ZERO;
        for (int month = 1; month <= 12; month++) {
            total = total.plus(paid.apply(year.atMonth(month)));
        }
        return total;
    }

    /**
     * The reference year's (ITA s. 180.2(1) "threshold amount").
     */
    Money recoveryThreshold() {
        Year reference = referenceYear();
        return taxRules.oasRecoveryThreshold(reference, InflationIndex.of(reference, Rate.ZERO));
    }

    /**
     * The planner's: an amount in the reference quarter's dollars in a year's, the average of its quarters' prices,
     * which fall as well as rise (the owner's choice, 2026-10-30: the plan's other amounts follow prices both ways).
     */
    private Factor yearIndex(Year year, InflationIndex prices) {
        BigDecimal total = BigDecimal.ZERO;
        for (int month = 1; month <= 12; month += 3) {
            total = total.add(indexed.prices(year.atMonth(month), prices).value());
        }
        return Factor.of(total.divide(FOUR, MC));
    }

    private Money monthlyPension(YearMonth month, LocalDate birth, OasEntitlement entitlement, InflationIndex prices) {
        var quarter = quarter(month, prices);
        return pensionFor(quarter.tables(), quarter.product(), month.isAfter(attains75(birth, month)), entitlement);
    }

    YearMonth attains75(LocalDate birth, YearMonth month) {
        return YearMonth.from(birth.plusYears(tables(Year.from(month)).getOlderAge()));
    }

    /** s. 7(1) to (5). */
    Money fullPension(YearMonth month, LocalDate birth, InflationIndex prices) {
        var full = OasEntitlement.payable(fullResidencyYears(Year.from(month)), 0);
        return monthlyPension(month, birth, full, prices);
    }

    OasTables withFullPension(YearMonth month, InflationIndex prices) {
        return quarter(month, prices).tables();
    }

    Money fullPensionFrom75(YearMonth month, InflationIndex prices) {
        var quarter = quarter(month, prices);
        return pensionFor(
                quarter.tables(),
                quarter.product(),
                true,
                OasEntitlement.payable(quarter.tables().getFullResidencyYears(), 0));
    }

    /**
     * The month's tables with its full pension (65 to 74): the one published for its quarter where the table has it
     * (s. 7(2)), adjusted quarter by quarter after the published one, else (an earlier year's) indexed back; and the
     * product Regulations s. 8(2) rounds a deferred one from (its amount, but for an adjusted quarter).
     */
    private Quarter quarter(YearMonth month, InflationIndex prices) {
        Map<YearMonth, Quarter> cache = prices.tables().of(this, ConcurrentHashMap::new);
        var cached = cache.get(month);
        if (cached != null) {
            return cached;
        }
        var tables = indexed.forMonth(month, prices);
        Year year = Year.from(month);
        var later = pension.findLater(month, prices);
        Quarter resolved;
        if (later.isPresent()) {
            resolved = Quarter.builder()
                    .tables(tables.withMaximumMonthly(later.get().amount()))
                    .product(later.get().product())
                    .build();
        } else {
            var published = tables(year);
            var earlier = published.findEarlierMaximumMonthly(month);
            YearMonth quarter = QuarterlyPension.quarterOf(month);
            if (earlier.isPresent() || quarter.equals(published.getQuarter())) {
                var full = earlier.map(tables::withMaximumMonthly).orElse(tables);
                resolved = Quarter.builder()
                        .tables(full)
                        .product(pension.publishedProduct(published, quarter))
                        .build();
            } else {
                resolved = Quarter.builder()
                        .tables(tables)
                        .product(published.getMaximumMonthly().toWorking().times(indexed.factor(month, prices)))
                        .build();
            }
        }
        cache.putIfAbsent(month, resolved);
        return resolved;
    }

    /**
     * To the cent, half up (Regulations s. 7, 8(2)): before 75 the pension as increased (s. 7.1(1), (2)); from 75 a
     * partial pension with no deferral is s. 3(3)'s share of the full pension s. 7(5) increases, any other the
     * increased pension with s. 7.1(5)'s or (6)'s 10%.
     */
    private static Money pensionFor(
            OasTables tables, WorkingMoney product, boolean from75, OasEntitlement entitlement) {
        if (!from75) {
            return increased(tables, product, entitlement);
        }
        if (entitlement.deferredMonths() <= 0 && entitlement.residencyYears() < tables.getFullResidencyYears()) {
            return partialPensionFrom75(tables, entitlement);
        }
        return increasedAt75(tables, increased(tables, product, entitlement));
    }

    /**
     * s. 7.1(1), (2), rounded once: a full pension from the quarter's unrounded product (Regulations s. 8(2)), a
     * partial one from the month's full pension (s. 3(3)).
     */
    private static Money increased(OasTables tables, WorkingMoney product, OasEntitlement entitlement) {
        WorkingMoney full = entitlement.residencyYears() >= tables.getFullResidencyYears()
                ? product
                : tables.getMaximumMonthly().toWorking();
        return cents(Entitlement.increasedPension(tables, full, entitlement));
    }

    /**
     * s. 7(5), 3(3): the full pension increased by 10% and rounded, then the partial pension's share of it.
     */
    private static Money partialPensionFrom75(OasTables tables, OasEntitlement entitlement) {
        Money fullFrom75 = increasedAt75(tables, tables.getMaximumMonthly());
        return cents(Entitlement.increasedPension(tables, fullFrom75.toWorking(), entitlement));
    }

    /**
     * s. 7(5), 7.1(5), (6): 10% more from the month after the month the person attains 75 in.
     */
    private static Money increasedAt75(OasTables tables, Money pension) {
        return cents(pension.toWorking().times(Rate.ONE.plus(tables.getOlderIncreaseRate())));
    }

    /** Half up to the cent, as a payment is (Regulations s. 7, 8(2)). */
    private static Money cents(WorkingMoney amount) {
        return amount.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    int fullResidencyYears(Year year) {
        return tables(year).getFullResidencyYears();
    }

    OasTables tables(Year year) {
        return tablesByYear().forYear(year);
    }

    TablesUsed tablesUsed(Year year) {
        return tablesByYear().used(year);
    }

    TablesUsed agreementsUsed() {
        return agreements.used();
    }

    Year referenceYear() {
        return tablesByYear().latestYear();
    }

    private ByYear<OasTables> tablesByYear() {
        return indexed.published();
    }

    @Builder(toBuilder = true)
    private record Quarter(OasTables tables, WorkingMoney product) {
        Quarter {
            requireNonNull(tables);
            requireNonNull(product);
        }
    }

    @Builder(toBuilder = true)
    record OasStart(OasEstimate estimate, Payments payments) {
        OasStart {
            requireNonNull(estimate);
            requireNonNull(payments);
        }
    }

    /**
     * The months a start pays: from the first payment (s. 8(1)), none from a suspension (s. 9(3)), and none after the
     * month of death (s. 8(3)).
     *
     * @param last the month of death; NEVER, none
     */
    @Builder(toBuilder = true)
    record PaidMonths(YearMonth first, List<OasEstimate.Suspension> suspensions, YearMonth last) {
        PaidMonths {
            requireNonNull(first);
            suspensions = List.copyOf(suspensions);
            requireNonNull(last);
        }

        boolean pays(YearMonth month) {
            return !month.isBefore(first)
                    && !month.isAfter(last)
                    && suspensions.stream().noneMatch(s -> s.covers(month));
        }
    }

    @Builder(toBuilder = true)
    record Payments(Function<YearMonth, Money> nominal, Function<YearMonth, Money> real) {

        static final Payments NONE = Payments.builder()
                .nominal(_ -> Money.ZERO)
                .real(_ -> Money.ZERO)
                .build();

        /**
         * From each later version's day, the most of this and that one's (SI/97-111 Art. 8(3): no "reduction in the
         * amount of a benefit to which entitlement was established prior to its entry into force").
         */
        Payments keptUnder(LocalDate from, Payments later) {
            YearMonth first = YearMonth.from(from);
            return Payments.builder()
                    .nominal(month -> month.isBefore(first)
                            ? nominal.apply(month)
                            : nominal.apply(month).max(later.nominal.apply(month)))
                    .real(month -> month.isBefore(first)
                            ? real.apply(month)
                            : real.apply(month).max(later.real.apply(month)))
                    .build();
        }

        Payments {
            requireNonNull(nominal);
            requireNonNull(real);
        }
    }
}
