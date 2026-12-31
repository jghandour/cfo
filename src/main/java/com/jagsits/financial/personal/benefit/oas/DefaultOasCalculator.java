package com.jagsits.financial.personal.benefit.oas;

import static com.jagsits.financial.personal.benefit.oas.OasPensionSteps.NEVER;
import static com.jagsits.financial.personal.benefit.oas.OasPensionSteps.firstPaymentAt;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.benefit.cpp.BreakEven;
import com.jagsits.financial.personal.benefit.oas.OasPensionSteps.OasStart;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;

/**
 * For each start age from 65 to 70, or the one start the request gives: the pension from its steps. Break-even is
 * before tax.
 */
@RequiredArgsConstructor
class DefaultOasCalculator implements OasCalculator {

    /**
     * The planner's: the break-even is looked for, and the tables reported, to this age.
     */
    private static final int LAST_AGE = 100;

    private final TablesByYear tablesUsed = new TablesByYear();
    private final OasPensionSteps steps;
    private final PersonalTaxRules taxRules;

    private final String engineVersion;

    @Override
    public OasEstimateResponse calculate(OasEstimateRequest asked) {
        var request = withResidencyYears(asked);
        var prices = prices(request);
        return switch (request.getStarts()) {
            case OasCalculator.OneStart one -> oneStart(request, one, prices);
            case OasCalculator.EachAge _ -> eachAge(request, prices);
        };
    }

    /**
     * One start's pension, its entitlement on its first payment's year's constants (the Act in force when it's
     * approved), paid to the month of death (NEVER: none).
     */
    private OasStart start(OasEstimateRequest request, YearMonth firstPayment, YearMonth death, InflationIndex prices) {
        var birth = request.getBirthDate();
        Year year = Year.from(firstPayment);
        var tables = steps.tables(year);
        LocalDate approval = OasPensionSteps.approval(tables, birth, steps.monthsAfter65(birth, year, firstPayment));
        var residence = steps.residence(request, year, approval, approval);
        var entitlement = Entitlement.entitlement(tables, approval, residence, request);
        var suspensions = Suspensions.suspensions(tables, residence, approval);
        var startPayments = new StartPayments(birth, firstPayment, death, prices, tables, approval, entitlement);
        var payments = startPayments.under(residence, suspensions);
        var later = steps.laterVersions(request, approval);
        if (!later.isEmpty()) {
            var versions = new ArrayList<LocalDate>(List.of(approval));
            var each = new ArrayList<List<OasEstimate.Suspension>>(List.of(suspensions));
            for (LocalDate version : later) {
                var under = steps.residence(request, year, approval, version);
                var suspended = Suspensions.suspensions(tables, under, approval);
                payments = payments.keptUnder(version, startPayments.under(under, suspended));
                versions.add(version);
                each.add(suspended);
            }
            suspensions = Suspensions.underVersions(versions, each);
        }
        YearMonth shownFrom = shownFrom(firstPayment);
        Year firstFullYear = OasPensionSteps.firstFullYear(shownFrom);
        YearMonth from75 = steps.attains75(birth).plusMonths(1);
        YearMonth from75Shown = from75.isBefore(shownFrom) ? shownFrom : from75;
        var nominal = OasPensionSteps.amounts(
                payments.nominal(),
                shownFrom,
                from75Shown,
                steps.nominalYear(payments.nominal(), firstFullYear, request.getOtherNetIncome(), prices));
        var real = OasPensionSteps.amounts(
                payments.real(),
                shownFrom,
                from75Shown,
                steps.realYear(payments.real(), firstFullYear, request.getOtherNetIncome()));
        var estimate = OasEstimate.builder()
                .startAge(OasPensionSteps.startAge(birth, firstPayment))
                .firstPayment(firstPayment)
                .firstFullYear(firstFullYear)
                .residencyYears(entitlement.residencyYears())
                .deferralIncreaseRate(entitlement.payable() ? steps.deferralIncrease(entitlement) : Rate.ZERO)
                .nominal(nominal)
                .real(real)
                .payable(entitlement.payable())
                .deferredMonths(entitlement.deferredMonths())
                .suspensions(
                        entitlement.payable() ? Suspensions.fromFirstPayment(suspensions, firstPayment) : List.of())
                .periodsAbroad(request.getPeriodsAbroad())
                .build();
        return OasStart.builder().estimate(estimate).payments(payments).build();
    }

    /**
     * The first month the response shows: the first payment's, or the first month the OAS has a pension published for
     * where it was first paid before it (its amounts for the months between aren't stored, so none is shown, and none
     * estimated).
     */
    private YearMonth shownFrom(YearMonth firstPayment) {
        YearMonth stored = steps.firstStoredMonth();
        return firstPayment.isBefore(stored) ? stored : firstPayment;
    }

    @RequiredArgsConstructor
    private final class StartPayments {

        private final LocalDate birth;
        private final YearMonth firstPayment;
        private final YearMonth death;
        private final InflationIndex prices;
        private final OasTables tables;
        private final LocalDate approval;
        private final OasEntitlement entitlement;

        OasPensionSteps.Payments under(OasResidence residence, List<OasEstimate.Suspension> suspensions) {
            if (!entitlement.payable()) {
                return OasPensionSteps.Payments.NONE;
            }
            var paid = OasPensionSteps.PaidMonths.builder()
                    .first(firstPayment)
                    .suspensions(suspensions)
                    .last(death)
                    .build();
            return steps.payments(
                    birth, paid, Entitlement.entitlementEachMonth(tables, residence, approval, entitlement), prices);
        }
    }

    private OasOneStartResponse oneStart(
            OasEstimateRequest request, OasCalculator.OneStart one, InflationIndex prices) {
        var started = start(
                request,
                one.getFirstPayment(),
                one.findDeath().map(OasCalculator.Death::getMonth).orElse(NEVER),
                prices);
        return OasOneStartResponse.builder()
                .engine(engine(request))
                .asOfYear(steps.referenceYear())
                .recoveryThreshold(steps.recoveryThreshold())
                .pension(started.estimate())
                .schedule(one.findScheduleUntil()
                        .map(until -> schedule(request.getBirthDate(), started, until, prices))
                        .orElse(List.of()))
                .build();
    }

    private EachAgeResponse eachAge(OasEstimateRequest request, InflationIndex prices) {
        var birth = request.getBirthDate();
        var reference = steps.tables(steps.referenceYear());
        var at65 = start(request, firstPaymentAt(birth, reference.getEarliestAge()), NEVER, prices);
        var estimates = new ArrayList<AgeEstimate>();
        estimates.add(AgeEstimate.builder().estimate(at65.estimate()).build());
        for (int age = reference.getEarliestAge() + 1; age <= reference.getLatestAge(); age++) {
            var later = start(request, firstPaymentAt(birth, age), NEVER, prices);
            var breakEven =
                    breakEven(birth, at65, later, shownFrom(at65.estimate().firstPayment()));
            estimates.add(AgeEstimate.builder()
                    .estimate(later.estimate())
                    .breakEvenVs65(breakEven)
                    .build());
        }
        return EachAgeResponse.builder()
                .engine(engine(request))
                .asOfYear(steps.referenceYear())
                .recoveryThreshold(steps.recoveryThreshold())
                .earliestAge(reference.getEarliestAge())
                .latestAge(reference.getLatestAge())
                .increaseAge(reference.getOlderAge())
                .breakEvenUntilAge(LAST_AGE)
                .estimates(estimates)
                .build();
    }

    private OasEstimateRequest withResidencyYears(OasEstimateRequest request) {
        return request.withResidencyYears(
                request.findResidencyYears().orElse(steps.fullResidencyYears(steps.referenceYear())));
    }

    private InflationIndex prices(OasEstimateRequest request) {
        return request.findPrices()
                .map(InflationIndexRequest::index)
                .orElseGet(() -> InflationIndex.of(steps.referenceYear(), request.getInflationRate()));
    }

    /**
     * Counted from the first month shown ({@code shownFrom}) where the earlier start was first paid before it: the
     * payments before it aren't shown, so they aren't counted.
     */
    private static BreakEven breakEven(LocalDate birth, OasStart at65, OasStart later, YearMonth shownFrom) {
        YearMonth first = at65.estimate().firstPayment();
        YearMonth from = first.isBefore(shownFrom) ? shownFrom : first;
        return BreakEven.builder()
                .real(BreakEven.find(
                        birth,
                        from,
                        LAST_AGE,
                        at65.payments().real(),
                        later.payments().real()))
                .nominal(BreakEven.find(
                        birth,
                        from,
                        LAST_AGE,
                        at65.payments().nominal(),
                        later.payments().nominal()))
                .build();
    }

    private List<OasPayment> schedule(LocalDate birth, OasStart started, YearMonth until, InflationIndex prices) {
        var schedule = new ArrayList<OasPayment>();
        for (YearMonth month = shownFrom(started.estimate().firstPayment());
                !month.isAfter(until);
                month = month.plusMonths(1)) {
            schedule.add(OasPayment.builder()
                    .month(month)
                    .paid(started.payments().nominal().apply(month))
                    .fullPension(steps.fullPension(month, birth, prices))
                    .build());
        }
        return schedule;
    }

    private Engine engine(OasEstimateRequest request) {
        return Engine.of(engineVersion, tablesUsed(request));
    }

    /**
     * The reference year's tables, and the OAS table each year from the first payment at 65 to LAST_AGE is indexed
     * from.
     */
    private TablesUsed tablesUsed(OasEstimateRequest request) {
        var birth = request.getBirthDate();
        Year reference = steps.referenceYear();
        Year last = Year.from(birth.plusYears(LAST_AGE));
        return Stream.iterate(
                        max(
                                Year.from(
                                        birth.plusYears(steps.tables(reference).getEarliestAge())
                                                .plusMonths(1)),
                                steps.firstStoredYear()),
                        y -> !y.isAfter(last),
                        y -> y.plusYears(1))
                .map(steps::tablesUsed)
                .collect(TablesUsed.summing())
                .plus(steps.tablesUsed(reference))
                .plus(taxRules.tablesUsed(reference))
                .plus(request.getAgreementPeriods().isEmpty() ? TablesUsed.NONE : steps.agreementsUsed());
    }

    private static Year max(Year a, Year b) {
        return a.isAfter(b) ? a : b;
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tablesUsed.get(year, y -> steps.tablesUsed(y).plus(taxRules.tablesUsed(y)));
    }
}
