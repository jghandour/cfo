package com.jagsits.financial.personal.benefit.cpp.specification;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.CalculatorYear;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.specification.SpecificationContextEngine;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.benefit.cpp.BreakEven;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator;
import com.jagsits.financial.personal.benefit.cpp.CppCalculator.CppEstimateResponse;
import com.jagsits.financial.personal.benefit.cpp.CppEarningsRecord;
import com.jagsits.financial.personal.benefit.cpp.CppEstimateNormalizer;
import com.jagsits.financial.personal.benefit.cpp.CppEstimateRequest;
import com.jagsits.financial.personal.benefit.cpp.CppInPay;
import com.jagsits.financial.personal.benefit.cpp.CppOneStartResponse;
import com.jagsits.financial.personal.benefit.cpp.CppPensionSource;
import com.jagsits.financial.personal.benefit.cpp.CppServiceCanadaEstimate;
import com.jagsits.financial.personal.benefit.cpp.FutureEarnings;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationContext;
import org.springframework.util.function.SingletonSupplier;

final class CppEngine {

    private static final SingletonSupplier<ApplicationContext> CONTEXT =
            SingletonSupplier.of(SpecificationContextEngine::context);

    private static final Supplier<Validator> VALIDATOR =
            SingletonSupplier.of(() -> CONTEXT.obtain().getBean(Validator.class));

    private static final Supplier<CppCalculator> CALCULATOR =
            SingletonSupplier.of(() -> CONTEXT.obtain().getBean(CppCalculator.class));
    private static final Supplier<CppEstimateNormalizer> NORMALIZER =
            SingletonSupplier.of(() -> CONTEXT.obtain().getBean(CppEstimateNormalizer.class));

    /** CPP Act s. 67(3.1). */
    private static final int LATEST_AGE = 70;

    private CppEngine() {}

    /** The years the estimate offers ({@code GET …/cpp/estimate/years}), published and estimated. */
    static List<Year> offeredYears() {
        return CONTEXT.obtain().getBean(PublishedYears.class).of(CALCULATOR.get()).years().stream()
                .map(CalculatorYear::year)
                .toList();
    }

    static List<CppModel.Estimate> estimate(CppModel.Case c) {
        return estimate(c, null);
    }

    /** With the case's income received by month and an election to stop made in {@code election} (null: none). */
    static List<CppModel.Estimate> estimate(CppModel.Case c, @Nullable YearMonth election) {
        var record = periods(CppEarningsRecord.builder(), c)
                .incomeReceived(moneyMap(c.received()))
                .selfEmployedEarnings(moneyMap(c.selfEmployed()))
                .earnings(moneyMap(c.earnings()));
        var future = c.future();
        if (future != null) {
            record.futureEarnings(FutureEarnings.builder()
                    .annualAmount(Money.of(future.annual()))
                    .untilDate(future.until())
                    .indexed(future.indexed())
                    .build());
        }
        var estimate = c.serviceCanada();
        var request = CppEstimateRequest.builder()
                .birthDate(c.birthDate())
                .inflationRate(Rate.of(c.inflationRate()))
                .asOfYear(c.asOfYear())
                .source(
                        estimate == null
                                ? record.build()
                                : CppServiceCanadaEstimate.builder()
                                        .annualAt65(Money.of(estimate))
                                        .build())
                .starts(CppCalculator.EachAge.builder().electedToStop(election).build())
                .prices(index(c, c.prices()))
                .wages(index(c, c.wages()))
                .build();
        return switch (respond(request)) {
            case CppCalculator.EachAgeResponse each ->
                each.estimates().stream().map(CppEngine::estimate).toList();
            case CppOneStartResponse _ -> throw new IllegalStateException("An EACH_AGE request's response");
        };
    }

    static CppModel.Pension oneStartPension(CppModel.Case c, YearMonth firstPayment) {
        var e = oneStart(oneStartRequest(c, firstPayment, firstPayment)).pension();
        return new CppModel.Pension(
                e.firstPayment(),
                mpea(e),
                cents(e.base()),
                cents(e.firstAdditional()),
                cents(e.secondAdditional()),
                factor(e.adjustmentFactor()),
                BigDecimal.ZERO,
                cents(e.nominal().monthly()));
    }

    record PostRetirement(BigDecimal monthly, NavigableMap<YearMonth, BigDecimal> inPay) {}

    /**
     * The calculator's post-retirement benefit for a year's earnings once the pension first paid in firstPayment is,
     * the contributor electing to stop contributing in {@code election} (null: none in the year).
     */
    static BigDecimal postRetirementBenefit(
            CppModel.Case c, Year year, BigDecimal earnings, YearMonth firstPayment, @Nullable YearMonth election) {
        return postRetirementBenefit(c, year, earnings, firstPayment, election, firstPayment)
                .monthly();
    }

    /**
     * As {@link #postRetirementBenefit(CppModel.Case, Year, BigDecimal, YearMonth, YearMonth)}, returning both the
     * monthly amount and the indexed {@code inPay} schedule to {@code until}.
     */
    static PostRetirement postRetirementBenefit(
            CppModel.Case c,
            Year year,
            BigDecimal earnings,
            YearMonth firstPayment,
            @Nullable YearMonth election,
            YearMonth until) {
        return postRetirementBenefit(c, year, earnings, firstPayment, election, null, until);
    }

    static PostRetirement postRetirementBenefit(
            CppModel.Case c,
            Year year,
            BigDecimal earnings,
            YearMonth firstPayment,
            @Nullable YearMonth election,
            @Nullable YearMonth death,
            YearMonth until) {
        var benefits = oneStart(CppEstimateRequest.builder()
                        .birthDate(c.birthDate())
                        .inflationRate(Rate.of(c.inflationRate()))
                        .asOfYear(c.asOfYear())
                        .source(record(c))
                        .starts(CppCalculator.OneStart.builder()
                                .firstPayment(firstPayment)
                                .scheduleUntil(later(firstPayment, until))
                                .death(
                                        death == null
                                                ? null
                                                : CppCalculator.Death.builder()
                                                        .date(death.atEndOfMonth())
                                                        .build())
                                .postRetirementEarnings(List.of(CppCalculator.PostRetirementEarnings.builder()
                                        .year(year)
                                        .earnings(Money.of(earnings))
                                        .build()))
                                .electedToStop(election)
                                .build())
                        .prices(index(c, c.prices()))
                        .wages(index(c, c.wages()))
                        .build())
                .postRetirementBenefits();
        var b = benefits.getFirst();
        return new PostRetirement(cents(b.monthly()), exactInPay(b.inPay()));
    }

    /**
     * The calculator's basis for a survivor's pension (what the projection calls when a contributor dies before their
     * pension), on the case's record with its future earnings, the case's inflation growing the YMPE.
     */
    static CppModel.Parts survivorBasis(CppModel.Case c, YearMonth death) {
        // Asked on the latest start, after any death the comparison draws: the basis is worked out from the death.
        var e = oneStart(pension(
                        c,
                        death,
                        YearMonth.from(c.birthDate().plusYears(LATEST_AGE)).plusMonths(1)))
                .findDeath()
                .flatMap(CppCalculator.DeathResponse::findSurvivorBasis)
                .orElseThrow(() -> new IllegalStateException("A death before the start has a basis"));
        return new CppModel.Parts(mpea(e), cents(e.base()), cents(e.firstAdditional()), cents(e.secondAdditional()));
    }

    /**
     * What the calculator's one start gives for each of the case's disabilities, its amounts in pay to {@code until},
     * the contributor dying in {@code death} (empty: none asked).
     */
    static List<CppModel.DisabilityBenefit> disabilityBenefits(
            CppModel.Case c, YearMonth firstPayment, @Nullable YearMonth death, YearMonth until) {
        var response = oneStart(CppEstimateRequest.builder()
                .birthDate(c.birthDate())
                .inflationRate(Rate.of(c.inflationRate()))
                .asOfYear(c.asOfYear())
                .source(record(c))
                .starts(CppCalculator.OneStart.builder()
                        .firstPayment(firstPayment)
                        .scheduleUntil(until.isBefore(firstPayment) ? firstPayment : until)
                        .death(
                                death == null
                                        ? null
                                        : CppCalculator.Death.builder()
                                                .date(death.atDay(1))
                                                .build())
                        .build())
                .prices(index(c, c.prices()))
                .wages(index(c, c.wages()))
                .build());
        return response.disabilities().stream()
                .map(CppEngine::disabilityBenefit)
                .toList();
    }

    /**
     * The calculator's benefits for the case's children on one start, the contributor dying in {@code death} (empty:
     * none asked) with a {@code survivor} born when they were or none, amounts in pay to {@code until}.
     */
    static List<CppModel.ChildBenefit> childBenefits(
            CppModel.Case c,
            YearMonth firstPayment,
            @Nullable YearMonth death,
            boolean survivor,
            List<CppModel.Child> children,
            YearMonth until) {
        var response = oneStart(CppEstimateRequest.builder()
                .birthDate(c.birthDate())
                .inflationRate(Rate.of(c.inflationRate()))
                .asOfYear(c.asOfYear())
                .source(record(c))
                .starts(CppCalculator.OneStart.builder()
                        .firstPayment(firstPayment)
                        .scheduleUntil(until.isBefore(firstPayment) ? firstPayment : until)
                        .death(
                                death == null
                                        ? null
                                        : CppCalculator.Death.builder()
                                                .date(death.atDay(1))
                                                .survivor(
                                                        survivor
                                                                ? CppCalculator.Survivor.builder()
                                                                        .birthDate(c.birthDate())
                                                                        .build()
                                                                : null)
                                                .build())
                        .children(children.stream()
                                .map(child -> CppCalculator.Child.builder()
                                        .birthDate(child.birthDate())
                                        .death(child.death())
                                        .school(child.school().stream()
                                                .map(s -> CppCalculator.SchoolAttendance.builder()
                                                        .from(s.from())
                                                        .to(s.to())
                                                        .attendance(
                                                                s.partTime()
                                                                        ? CppCalculator.SchoolAttendance.Type.PART_TIME
                                                                        : CppCalculator.SchoolAttendance.Type.FULL_TIME)
                                                        .build())
                                                .toList())
                                        .build())
                                .toList())
                        .build())
                .prices(index(c, c.prices()))
                .wages(index(c, c.wages()))
                .build());
        return response.children().stream()
                .map(b -> CppModel.ChildBenefit.builder()
                        .type(
                                switch (b.type()) {
                                    case DISABLED_CONTRIBUTORS_CHILD ->
                                        CppModel.ChildBenefitType.DISABLED_CONTRIBUTORS_CHILD;
                                    case ORPHAN -> CppModel.ChildBenefitType.ORPHAN;
                                })
                        .child(b.child())
                        .presumedResponsible(b.findPresumedResponsible()
                                .map(r -> switch (r) {
                                    case CONTRIBUTOR -> CppModel.Responsible.CONTRIBUTOR;
                                    case SURVIVOR -> CppModel.Responsible.SURVIVOR;
                                })
                                .orElse(null))
                        .paidToChildFrom(b.findPaidToChildFrom().orElse(null))
                        .first(b.firstPayment())
                        .last(b.lastPayment())
                        .partTime(b.partTimeStudent())
                        .inPay(inPay(b.inPay()))
                        .build())
                .toList();
    }

    private static CppModel.DisabilityBenefit disabilityBenefit(CppCalculator.DisabilityBenefit benefit) {
        return switch (benefit) {
            case CppCalculator.DisabilityPension p ->
                CppModel.DisabilityBenefit.builder()
                        .type(CppModel.BenefitType.DISABILITY_PENSION)
                        .deemed(p.deemed())
                        .qualification(p.findQualification()
                                .map(CppEngine::qualification)
                                .orElse(null))
                        .first(p.firstPayment())
                        .last(p.lastPayment())
                        .parts(new CppModel.Parts(
                                cents(p.mpea()),
                                cents(p.base()),
                                cents(p.firstAdditional()),
                                cents(p.secondAdditional())))
                        .flatRate(cents(p.flatRate()))
                        .monthly(cents(p.monthly()))
                        .inPay(inPay(p.inPay()))
                        .retirementFrom(p.retirementFrom())
                        .build();
            case CppCalculator.PostRetirementDisabilityBenefit p -> {
                var inPay = inPay(p.inPay());
                yield CppModel.DisabilityBenefit.builder()
                        .type(CppModel.BenefitType.POST_RETIREMENT_DISABILITY_BENEFIT)
                        .deemed(p.deemed())
                        .qualification(qualification(p.qualification()))
                        .first(p.firstPayment())
                        .last(p.lastPayment())
                        .flatRate(BigDecimal.ZERO)
                        .monthly(
                                inPay.isEmpty()
                                        ? BigDecimal.ZERO
                                        : inPay.firstEntry().getValue())
                        .inPay(inPay)
                        .build();
            }
            case CppCalculator.NoDisabilityBenefit n ->
                CppModel.DisabilityBenefit.none(
                        n.deemed(),
                        n.findQualification().map(CppEngine::qualification).orElse(null));
        };
    }

    private static CppModel.DisabilityQualification qualification(CppCalculator.DisabilityQualification q) {
        return new CppModel.DisabilityQualification(
                q.countedYears(), q.contributedYears(), q.contributedOfLastYears(), q.qualifies());
    }

    /**
     * The calculator's by month as the model's ({@link CppModel#inPay(Map)}: the first entry, January's and each that
     * changes the amount), so the two compare month by month.
     */
    private static NavigableMap<YearMonth, BigDecimal> inPay(Map<YearMonth, Money> inPay) {
        var byMonth = new TreeMap<YearMonth, BigDecimal>();
        inPay.forEach((month, amount) -> byMonth.put(month, cents(amount)));
        return CppModel.inPay(byMonth);
    }

    /** Exact key-for-key conversion of an {@code inPay} map without collapsing entries. */
    private static NavigableMap<YearMonth, BigDecimal> exactInPay(Map<YearMonth, Money> inPay) {
        var byMonth = new TreeMap<YearMonth, BigDecimal>();
        inPay.forEach((month, amount) -> byMonth.put(month, cents(amount)));
        return byMonth;
    }

    /** The retirement pension in pay on one start asked from {@code firstPayment} to {@code until}, by month. */
    static NavigableMap<YearMonth, BigDecimal> retirementInPay(
            CppModel.Case c, YearMonth firstPayment, YearMonth until) {
        return inPay(oneStart(oneStartRequest(c, firstPayment, until)).inPay());
    }

    /** The paths the endpoint refuses on the case's request, one start from {@code firstPayment} (empty: each age). */
    static SortedSet<String> refusals(CppModel.Case c, @Nullable YearMonth firstPayment) {
        var request = firstPayment == null
                ? CppEstimateRequest.builder()
                        .birthDate(c.birthDate())
                        .inflationRate(Rate.of(c.inflationRate()))
                        .asOfYear(c.asOfYear())
                        .source(record(c))
                        .starts(CppCalculator.EachAge.builder().build())
                        .prices(index(c, c.prices()))
                        .wages(index(c, c.wages()))
                        .build()
                : oneStartRequest(c, firstPayment, firstPayment);
        var out = new TreeSet<String>();
        VALIDATOR.get().validate(request).stream().map(ValidationError::of).forEach(e -> out.add(e.field()));
        return out;
    }

    private static CppEstimateRequest oneStartRequest(CppModel.Case c, YearMonth firstPayment, YearMonth until) {
        return CppEstimateRequest.builder()
                .birthDate(c.birthDate())
                .inflationRate(Rate.of(c.inflationRate()))
                .asOfYear(c.asOfYear())
                .source(record(c))
                .starts(CppCalculator.OneStart.builder()
                        .firstPayment(firstPayment)
                        .scheduleUntil(until)
                        .build())
                .prices(index(c, c.prices()))
                .wages(index(c, c.wages()))
                .build();
    }

    static CppModel.Qualification survivorQualification(CppModel.Case c, YearMonth death, YearMonth firstPayment) {
        var q = death(oneStart(pension(c, death, firstPayment))).qualification();
        return switch (q) {
            case CppCalculator.CountedQualification counted ->
                new CppModel.Qualification(counted.contributedYears(), counted.countedYears(), counted.qualifies());
            case CppCalculator.AssumedQualification _ -> new CppModel.Qualification(0, 0, true);
        };
    }

    static List<CppModel.SurvivorPayment> survivorPension(
            CppModel.Case c, LocalDate died, YearMonth firstPayment, CppModel.Survivor survivor, YearMonth until) {
        // A schedule runs at least to the first payment: the months past until are dropped.
        return death(oneStart(pension(c, died, firstPayment, survivor, until))).survivorPension().stream()
                .filter(p -> !p.month().isAfter(until))
                .map(p -> new CppModel.SurvivorPayment(
                        p.month(),
                        cents(p.paid()),
                        cents(p.disabilityPension()),
                        cents(p.reduction()),
                        cents(p.retirementPension())))
                .toList();
    }

    /**
     * The paths of the fields the endpoint refuses on the survivor's pension's request, as it arrives: each as the
     * endpoint reports it ({@link ValidationError#of(jakarta.validation.ConstraintViolation)}).
     */
    static SortedSet<String> survivorRefusals(
            CppModel.Case c, LocalDate died, YearMonth firstPayment, CppModel.Survivor survivor, YearMonth until) {
        var out = new TreeSet<String>();
        VALIDATOR.get().validate(pension(c, died, firstPayment, survivor, until)).stream()
                .map(ValidationError::of)
                .forEach(e -> out.add(e.field()));
        return out;
    }

    static List<Year> yearsInPay(CppModel.Case c, YearMonth death, YearMonth firstPayment, YearMonth until) {
        return oneStart(pension(c, death.atDay(1), firstPayment, null, until)).inPay().keySet().stream()
                .map(Year::from)
                .distinct()
                .toList();
    }

    static BigDecimal deathBenefit(
            CppModel.Case c, LocalDate died, YearMonth firstPayment, CppModel.@Nullable Survivor survivor) {
        YearMonth death = YearMonth.from(died);
        return cents(death(oneStart(
                        pension(c, died, firstPayment, survivor, firstPayment.isAfter(death) ? firstPayment : death)))
                .deathBenefit());
    }

    /**
     * The calculator's pension sharing on one start, the contributor dead in {@code death} (empty: none asked), each
     * month it runs to {@code until}: its months, portions and amounts paid, each to the cent.
     */
    static CppModel.Assignment assignment(
            CppModel.Case c,
            YearMonth firstPayment,
            @Nullable YearMonth death,
            CppModel.Spouse spouse,
            CppModel.Sharing sharing,
            YearMonth until) {
        CppModel.Case other = spouse.record();
        CppCalculator.AssignmentSpouse assigned = other == null
                ? CppCalculator.NonContributingSpouse.builder()
                        .birthDate(spouse.birthDate())
                        .contributorFrom(spouse.contributorFrom())
                        .death(spouse.death())
                        .build()
                : CppCalculator.ContributingSpouse.builder()
                        .birthDate(spouse.birthDate())
                        .source(record(other))
                        .firstPayment(requireNonNull(spouse.firstPayment()))
                        .death(spouse.death())
                        .electedToStop(spouse.election())
                        .build();
        var response = oneStart(CppEstimateRequest.builder()
                        .birthDate(c.birthDate())
                        .inflationRate(Rate.of(c.inflationRate()))
                        .asOfYear(c.asOfYear())
                        .source(record(c))
                        .starts(CppCalculator.OneStart.builder()
                                .firstPayment(firstPayment)
                                .scheduleUntil(until)
                                .death(
                                        death == null
                                                ? null
                                                : CppCalculator.Death.builder()
                                                        .date(death.atDay(1))
                                                        .build())
                                .assignment(CppCalculator.Assignment.builder()
                                        .approved(sharing.approved())
                                        .spouse(assigned)
                                        .cohabitedFrom(sharing.cohabitedFrom())
                                        .livingApartFrom(sharing.livingApartFrom())
                                        .divorced(sharing.divorced())
                                        .build())
                                .build())
                        .prices(index(c, c.prices()))
                        .wages(index(c, c.wages()))
                        .build())
                .findAssignment()
                .orElseThrow(() -> new IllegalStateException("An assignment asked is worked out"));
        YearMonth last =
                response.findCeases().filter(ceases -> ceases.isBefore(until)).orElse(until);
        var months = new ArrayList<CppModel.AssignedMonth>();
        if (!response.inPay().isEmpty()) {
            if (last.isBefore(response.commences())
                    || response.inPay().lastKey().isAfter(last)) {
                throw new AssertionError("Assignment inPay has stale key "
                        + response.inPay().lastKey()
                        + " past last payable month "
                        + last);
            }
            for (YearMonth m = response.inPay().firstKey(); !m.isAfter(last); m = m.plusMonths(1)) {
                var paid = CppInPay.at(response.inPay(), m);
                months.add(new CppModel.AssignedMonth(
                        m,
                        portions(paid.toSpouse()),
                        portions(paid.toContributor()),
                        cents(paid.contributorPaid()),
                        cents(paid.spousePaid())));
            }
        }
        var sp = response.spousePension();
        CppModel.Pension spousePension = sp == null
                ? null
                : new CppModel.Pension(
                        sp.firstPayment(),
                        sp instanceof CppCalculator.CppEstimate.FromEarnings earnings
                                ? cents(earnings.mpea())
                                : CppModel.cents(BigDecimal.ZERO),
                        cents(sp.base()),
                        cents(sp.firstAdditional()),
                        cents(sp.secondAdditional()),
                        factor(sp.adjustmentFactor()),
                        BigDecimal.ZERO,
                        cents(sp.nominal().monthly()));
        return new CppModel.Assignment(
                response.jointContributoryMonths(),
                response.firstAdditionalJointContributoryMonths(),
                response.secondAdditionalJointContributoryMonths(),
                response.cohabitationMonths(),
                response.commences(),
                response.ceases(),
                spousePension,
                months);
    }

    private static CppModel.Portions portions(CppCalculator.AssignedPortion portion) {
        return new CppModel.Portions(
                cents(portion.base()), cents(portion.firstAdditional()), cents(portion.secondAdditional()));
    }

    private static CppCalculator.DeathResponse death(CppOneStartResponse response) {
        return response.findDeath().orElseThrow(() -> new IllegalStateException("A death asked has what it leaves"));
    }

    /**
     * The calculator's answer for a case whose record gives income received by month, the pension asked from {@code
     * firstPayment} with {@code death} (null: none) and an election to stop made in {@code election} (null: none): the
     * pension, what each disability gives, and each year's post-retirement benefit from the months received.
     */
    static Received received(
            CppModel.Case c, YearMonth firstPayment, @Nullable YearMonth death, @Nullable YearMonth election) {
        var response = oneStart(CppEstimateRequest.builder()
                .birthDate(c.birthDate())
                .inflationRate(Rate.of(c.inflationRate()))
                .asOfYear(c.asOfYear())
                .source(record(c))
                .starts(CppCalculator.OneStart.builder()
                        .firstPayment(firstPayment)
                        .scheduleUntil(later(firstPayment, CppModel.reaches(YearMonth.from(c.birthDate()), LATEST_AGE)))
                        .death(
                                death == null
                                        ? null
                                        : CppCalculator.Death.builder()
                                                .date(death.atDay(1))
                                                .build())
                        .electedToStop(election)
                        .build())
                .prices(index(c, c.prices()))
                .wages(index(c, c.wages()))
                .build());
        var benefits = new TreeMap<Year, PostRetirement>();
        response.postRetirementBenefits()
                .forEach(b -> benefits.put(b.year(), new PostRetirement(cents(b.monthly()), exactInPay(b.inPay()))));
        return new Received(
                response.pension().firstPayment(),
                cents(response.pension().nominal().monthly()),
                response.disabilities().stream()
                        .map(CppEngine::disabilityBenefit)
                        .toList(),
                benefits);
    }

    private static YearMonth later(YearMonth a, YearMonth b) {
        return a.isAfter(b) ? a : b;
    }

    record Received(
            YearMonth firstPayment,
            BigDecimal monthly,
            List<CppModel.DisabilityBenefit> disabilities,
            Map<Year, PostRetirement> postRetirementBenefits) {}

    private static CppOneStartResponse oneStart(CppEstimateRequest request) {
        return switch (respond(request)) {
            case CppOneStartResponse one -> one;
            case CppCalculator.EachAgeResponse _ -> throw new IllegalStateException("A ONE_START request's response");
        };
    }

    private static CppEstimateRequest pension(CppModel.Case c, YearMonth death, YearMonth firstPayment) {
        return pension(c, death.atDay(1), firstPayment, null, firstPayment);
    }

    /**
     * The projection's request: one start from the case's record, with a death and its survivor, the case's inflation
     * growing the YMPE and standing in for prices.
     */
    private static CppEstimateRequest pension(
            CppModel.Case c,
            LocalDate died,
            YearMonth firstPayment,
            CppModel.@Nullable Survivor survivor,
            YearMonth until) {
        var dead = CppCalculator.Death.builder().date(died);
        if (survivor != null) {
            var own = survivor.own();
            dead.survivor(CppCalculator.Survivor.builder()
                    .birthDate(survivor.birthDate())
                    .retirementPension(
                            own == null
                                    ? null
                                    : CppCalculator.RetirementPension.builder()
                                            .firstPayment(own.firstPayment())
                                            .indexedFrom(own.indexedFrom())
                                            .base(Money.of(own.base()))
                                            .firstAdditional(Money.of(own.first()))
                                            .secondAdditional(Money.of(own.second()))
                                            .adjustmentFactor(
                                                    own.adjustmentFactor() == null
                                                            ? null
                                                            : Factor.of(own.adjustmentFactor()))
                                            .reworked(own.reworked().stream()
                                                    .map(r -> CppCalculator.ReworkedRetirementPension.builder()
                                                            .from(r.from())
                                                            .base(Money.of(r.base()))
                                                            .firstAdditional(Money.of(r.first()))
                                                            .secondAdditional(Money.of(r.second()))
                                                            .adjustmentFactor(Factor.of(r.adjustmentFactor()))
                                                            .build())
                                                    .toList())
                                            .build())
                    .dependentChildrenUntil(survivor.dependentChildrenUntil())
                    .disabilities(survivor.disabled().stream()
                            .map(d -> CppCalculator.DisabledMonths.builder()
                                    .from(d.from())
                                    .to(d.to())
                                    .build())
                            .toList())
                    .marriage(
                            survivor.marriage() == null
                                    ? null
                                    : CppCalculator.Marriage.builder()
                                            .date(survivor.marriage().date())
                                            .cohabitedFrom(survivor.marriage().cohabitedFrom())
                                            .survivalExpected(
                                                    survivor.marriage().survivalExpected())
                                            .build())
                    .dividedWhileSeparated(survivor.dividedWhileSeparated())
                    .dividedWhileSeparatedIn(survivor.dividedWhileSeparatedIn())
                    .disabilityPensions(survivor.disabilityPensions().stream()
                            .map(d -> CppCalculator.OwnDisabilityPension.builder()
                                    .deemed(d.deemed())
                                    .firstPayment(d.first())
                                    .lastPayment(d.last())
                                    .flatRate(Money.of(d.flatRate()))
                                    .base(Money.of(d.base()))
                                    .firstAdditional(Money.of(d.firstAdditional()))
                                    .secondAdditional(Money.of(d.secondAdditional()))
                                    .build())
                            .toList())
                    .postRetirementDisabilityBenefits(survivor.postRetirementDisabilityBenefits().stream()
                            .map(run -> CppCalculator.OwnPostRetirementDisabilityBenefit.builder()
                                    .firstPayment(run.from())
                                    .lastPayment(requireNonNull(run.to()))
                                    .build())
                            .toList())
                    .fullDisabilityPensionRequest(
                            survivor.fullDisabilityRequest() == null
                                    ? null
                                    : CppCalculator.FullDisabilityPensionRequest.builder()
                                            .prejudicedBySurvivorsPension(survivor.fullDisabilityRequest()
                                                    .prejudicedBySurvivorsPension())
                                            .prejudicedByDisabilityPension(survivor.fullDisabilityRequest()
                                                    .prejudicedByDisabilityPension())
                                            .toApplicantsAdvantage(survivor.fullDisabilityRequest()
                                                    .toApplicantsAdvantage())
                                            .build())
                    .build());
        }
        YearMonth last = until.isBefore(firstPayment) ? firstPayment : until;
        return CppEstimateRequest.builder()
                .birthDate(c.birthDate())
                .inflationRate(Rate.of(c.inflationRate()))
                .asOfYear(c.asOfYear())
                .source(record(c))
                .starts(CppCalculator.OneStart.builder()
                        .firstPayment(firstPayment)
                        .scheduleUntil(last)
                        .death(dead.build())
                        .build())
                .prices(index(c, c.prices()))
                .wages(index(c, c.wages()))
                .build();
    }

    private static CppEarningsRecord.CppEarningsRecordBuilder<?, ?> periods(
            CppEarningsRecord.CppEarningsRecordBuilder<?, ?> record, CppModel.Case c) {
        var divisions = c.divisions().stream()
                .map(d -> CppEarningsRecord.EarningsDivision.builder()
                        .from(d.from())
                        .to(d.to())
                        .spouseBirthDate(d.spouseBirthDate())
                        .spouseRetirementPensionFrom(d.spousePensionFrom())
                        .tookPlace(d.tookPlace())
                        .spouseEarnings(moneyMap(d.spouseEarnings()))
                        .spouseDisabilities(d.spouseDisabilities().stream()
                                .map(s -> CppEarningsRecord.Disability.builder()
                                        .from(s.deemed())
                                        .to(s.ceases())
                                        .build())
                                .toList())
                        .build())
                .toList();
        var familyAllowanceMonths = c.givenFamilyAllowance().stream()
                .map(m -> CppEarningsRecord.FamilyAllowanceMonths.builder()
                        .from(m.from())
                        .to(requireNonNull(m.to()))
                        .childBorn(c.givenChildrenBorn().get(m))
                        .build())
                .toList();
        var disabilities = c.disabilities().stream()
                .map(d -> CppEarningsRecord.Disability.builder()
                        .from(d.deemed())
                        .to(d.ceases())
                        .becameDisabled(d.became().equals(d.deemed()) ? null : d.became())
                        .applied(d.applied())
                        .build())
                .toList();
        return record.divisions(divisions)
                .familyAllowanceMonths(familyAllowanceMonths)
                .disabilities(disabilities);
    }

    private static InflationIndexRequest index(CppModel.Case c, CppModel.Growth growth) {
        var rates = new TreeMap<Year, Rate>();
        growth.rates().forEach((year, rate) -> rates.put(year, Rate.of(rate)));
        return InflationIndexRequest.builder()
                .base(c.asOfYear())
                .rate(Rate.of(growth.rate()))
                .rates(rates)
                .build();
    }

    private static CppPensionSource record(CppModel.Case c) {
        var estimate = c.serviceCanada();
        if (estimate != null) {
            return CppServiceCanadaEstimate.builder()
                    .annualAt65(Money.of(estimate))
                    .incomeReceived(moneyMap(c.received()))
                    .build();
        }
        return periods(CppEarningsRecord.builder(), c)
                .earnings(moneyMap(c.record()))
                .incomeReceived(moneyMap(c.received()))
                .selfEmployedEarnings(moneyMap(c.selfEmployed()))
                .build();
    }

    private static <K> Map<K, Money> moneyMap(Map<K, BigDecimal> amounts) {
        var out = new LinkedHashMap<K, Money>();
        amounts.forEach((k, v) -> out.put(k, Money.of(v)));
        return out;
    }

    /** Service Canada's estimate has no MPEA: the model's is zero. */
    private static BigDecimal mpea(CppCalculator.CppEstimate e) {
        return switch (e) {
            case CppCalculator.CppEstimate.FromEarnings earnings -> cents(earnings.mpea());
            case CppCalculator.CppEstimate.FromServiceCanada _ -> BigDecimal.ZERO;
        };
    }

    private static CppModel.Estimate estimate(CppCalculator.AgeEstimate a) {
        var e = a.pension();
        return CppModel.Estimate.builder()
                .startAge(e.startAge())
                .firstPayment(e.firstPayment().atDay(1))
                .mpea(mpea(e))
                .base(cents(e.base()))
                .firstAdditional(cents(e.firstAdditional()))
                .secondAdditional(cents(e.secondAdditional()))
                .adjustmentFactor(factor(e.adjustmentFactor()))
                .nominal(cents(e.nominal().monthly()))
                .real(cents(a.real().monthly()))
                .breakEvenVs60Real(point(a.breakEvenVs60(), BreakEven::real))
                .breakEvenVs60Nominal(point(a.breakEvenVs60(), BreakEven::nominal))
                .breakEvenVs65Real(point(a.breakEvenVs65(), BreakEven::real))
                .breakEvenVs65Nominal(point(a.breakEvenVs65(), BreakEven::nominal))
                .build();
    }

    private static CppModel.@Nullable BreakEven point(
            @Nullable BreakEven breakEven, Function<BreakEven, BreakEven.@Nullable Point> side) {
        BreakEven.Point point = breakEven == null ? null : side.apply(breakEven);
        return point == null
                ? null
                : CppModel.BreakEven.builder()
                        .age(point.age())
                        .month(point.date())
                        .build();
    }

    /** As the API writes it. */
    private static BigDecimal cents(Money money) {
        return money.amount();
    }

    private static BigDecimal factor(Factor factor) {
        return factor.value().stripTrailingZeros();
    }

    /** The request as the endpoint takes it: through its normalizer, then the calculator. */
    private static CppEstimateResponse respond(CppEstimateRequest request) {
        return CALCULATOR.get().calculate(NORMALIZER.get().normalize(request));
    }
}
