package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.benefit.oas.AllowanceAmounts;
import com.jagsits.financial.personal.benefit.oas.GisCalculator;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.personal.benefit.oas.OasRules;
import com.jagsits.financial.personal.benefit.oas.ProvincialGisSupplement;
import com.jagsits.financial.personal.benefit.payment.BenefitPaymentDates;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The GIS, the Allowances and the province's top-up for each month, paid with the OAS pension
 * (reference/benefits/payment-dates/federal.json) into the cash-flow account, as the calculator works them out from
 * each person's facts and the base year's incomes: the plan fills the request (GisRequests), the statements of
 * estimated income filed are chosen (GisStatements), the calculator decides who may be paid what, and the province
 * adjusts what it paid on a year not yet run (ProvincialGisAdjustment). None for months whose base year is before the
 * projection.
 */
final class GisSchedule implements BenefitSchedule {

    private final GisCalculator calculator;
    private final OasRules oasRules;
    private final BenefitPaymentDates paymentDates;
    private final GisStatements statements;
    private final ProvincialGisAdjustment adjustment;
    private final ByProvince<ProvincialGisSupplement> supplements;

    GisSchedule(
            GisCalculator calculator,
            OasRules oasRules,
            BenefitPaymentDates paymentDates,
            ByProvince<ProvincialGisSupplement> supplements) {
        this.calculator = calculator;
        this.oasRules = oasRules;
        this.paymentDates = paymentDates;
        this.statements = new GisStatements(supplements, new ProvincialGisStatements());
        this.adjustment = new ProvincialGisAdjustment(calculator, paymentDates, supplements);
        this.supplements = supplements;
    }

    @Override
    public List<HouseholdFlow.Scheduled> payments(Inputs inputs) {
        var payments = new ArrayList<HouseholdFlow.Scheduled>();
        var year = new GisYear(calculator::calculate);
        inputs.statementsFiled().forgetBefore(inputs.year());
        adjustment.payOwed(payments, inputs, year);
        var federal = federalOwed(payments, inputs);
        YearMonth nextJune = inputs.year().plusYears(1).atMonth(Month.JUNE);
        for (var person : inputs.people()) {
            if (!reachedGisOrAllowanceAge(person, nextJune, inputs)) {
                continue;
            }
            for (int month = 1; month <= 12; month++) {
                benefits(payments, person, inputs, month, year);
            }
        }
        federal.forEach((id, paid) ->
                year.paid.merge(GisYear.PersonMonth.of(id, inputs.year().atMonth(1)), paid, Money::plus));
        return payments;
    }

    /**
     * Whether {@code person} reaches Allowance age or OAS pension age by June of {@code year + 1} (the end of the
     * benefit year starting this July): before then they can neither receive GIS/Allowance nor have any prior excess
     * or statement reaching into next year.
     */
    private boolean reachedGisOrAllowanceAge(Taxpayer person, YearMonth nextJune, Inputs inputs) {
        if (!nextJune.isBefore(oasRules.allowanceFrom(person.getBirthDate()))) {
            return true;
        }
        var oas = inputs.oasPensions().get(person.getId());
        return oas != null
                && oas.pension().payable()
                && !nextJune.isBefore(oas.pension().firstPayment());
    }

    /**
     * What a base year's reassessment found owed federally, paid with January's payment (s. 18(b)); for one who has
     * died by then, what their estate still owes of a recovery (s. 37(2)), paid out of the household's cash-flow account
     * then (a convention: once the death is known, as the Minister recovers it), or what is still owed to it past the
     * debt, paid to it into the account.
     *
     * @return what each was paid
     */
    private Map<PersonId, Money> federalOwed(List<HouseholdFlow.Scheduled> payments, Inputs inputs) {
        if (!inputs.gisAdjustments().federalDue()) {
            return Map.of();
        }
        LocalDate date = paymentDates.paymentDate(inputs.year().atMonth(1));
        var adjustments = inputs.gisAdjustments();
        adjustments.takeEstates(id -> !inputs.isAliveOn(id, date)).forEach((id, settled) -> {
            if (settled.debt().isPositive()) {
                payments.add(HouseholdFlow.BenefitSetOff.builder()
                        .date(date)
                        .amount(settled.debt())
                        .fromAccountId(inputs.cashFlowAccountId())
                        .personId(id)
                        .build());
            }
            var read = paymentDates.tablesUsed();
            inputs.deposit(payments, date, id, HouseholdFlow.Benefit.Program.GIS, settled.supplement(), read);
            inputs.deposit(payments, date, id, HouseholdFlow.Benefit.Program.ALLOWANCE, settled.allowance(), read);
        });
        var paid = new LinkedHashMap<PersonId, Money>();
        adjustments.takeFederalOwed(_ -> true).forEach((id, owed) -> {
            inputs.deposit(
                    payments,
                    date,
                    id,
                    HouseholdFlow.Benefit.Program.GIS,
                    owed.supplement(),
                    paymentDates.tablesUsed());
            inputs.deposit(
                    payments,
                    date,
                    id,
                    HouseholdFlow.Benefit.Program.ALLOWANCE,
                    owed.allowance(),
                    paymentDates.tablesUsed());
            paid.put(id, owed.supplement().plus(owed.allowance()).atLeastZero());
        });
        return paid;
    }

    /** What is owed on the province's top-up paid on a year that has just run (ProvincialGisAdjustment.determine). */
    Map<PersonId, Money> determine(Inputs next) {
        return adjustment.determine(next);
    }

    /** The month's benefit the calculator finds for the person, booked on its payment date. */
    private void benefits(
            List<HouseholdFlow.Scheduled> payments, Taxpayer person, Inputs inputs, int month, GisYear gisYear) {
        Year year = inputs.year();
        LocalDate date = paymentDates.paymentDate(year.atMonth(month));
        if (!inputs.isPaid(date)) {
            return;
        }
        var current = YearMonth.from(date);
        var id = person.getId();
        var spouse = inputs.events().findSpouse(id, year);
        var request = statements.request(inputs, id, spouse.orElse(null), current, gisYear);
        if (request.isEmpty()) {
            return;
        }
        var chosen = statements.file(gisYear, request.get(), inputs, current, id, spouse.orElse(null));
        var gis = chosen.response().month(current);
        gisYear.paid.put(GisYear.PersonMonth.of(id, current), GisYear.received(gis));
        var arrears = chosen.arrears();
        if (arrears != null && gisYear.arrearsPaid.add(id)) {
            payArrears(payments, inputs, gisYear, date, id, chosen);
        }
        var benefit =
                gis.findEligibility().map(GisCalculator.Eligibility::benefit).orElse(GisCalculator.Benefit.NONE);
        var inEffect = chosen.inEffect(current);
        if (current.getMonthValue() >= 7) {
            inputs.gisAdjustments().paidOnBaseYear(id, inEffect.request(), paidMonth(gis, benefit));
        }
        var withheld = withheld(inputs, inEffect, id, current, gisYear);
        setOff(payments, inputs, date, id, withheld);
        if (benefit != GisCalculator.Benefit.GIS) {
            gisYear.receivedProvincially(id, current, Money.ZERO);
        }
        if (benefit == GisCalculator.Benefit.NONE && gis.gisTables().isEmpty()) {
            return;
        }
        inputs.booked().read(oasRules.tablesUsed(year));
        inputs.booked().read(gis.gisTables());
        var read = gis.gisTables().plus(paymentDates.tablesUsed());
        switch (benefit) {
            case GIS -> {
                var monthly = gis.gis();
                if (monthly.base().isPositive() || monthly.topUp().isPositive()) {
                    inputs.deposit(payments, date, id, HouseholdFlow.Benefit.Program.GIS, monthly.base(), read);
                    inputs.deposit(payments, date, id, HouseholdFlow.Benefit.Program.GIS_TOP_UP, monthly.topUp(), read);
                }
                inputs.booked().read(gis.provincialTables());
                adjustment.shownOnAYearNotRun(inputs, inEffect, id, current, gis);
                Money net = gis.provincialSupplement().minus(withheld.provincialSupplement());
                gisYear.receivedProvincially(id, current, net);
                inputs.deposit(
                        payments,
                        date,
                        id,
                        HouseholdFlow.Benefit.Program.PROVINCIAL_GIS_SUPPLEMENT,
                        net,
                        gis.provincialTables().plus(paymentDates.tablesUsed()));
            }
            case ALLOWANCE ->
                allowance(payments, inputs, date, id, gis.findAllowance().orElse(AllowanceAmounts.NONE), read);
            case ALLOWANCE_FOR_THE_SURVIVOR ->
                allowance(
                        payments, inputs, date, id, gis.findSurvivorAllowance().orElse(AllowanceAmounts.NONE), read);
            case NONE -> {}
        }
    }

    /**
     * What is withheld of the month's payments to recover an earlier excess: the calculator asked the month with what
     * is still to be recovered as of it, its month's withheld taken.
     */
    private GisCalculator.Withheld withheld(
            Inputs inputs, GisFiling filing, PersonId id, YearMonth month, GisYear year) {
        var adjustments = inputs.gisAdjustments();
        var province = supplements.get(filing.request().getProvince());
        var recovering = adjustments.recovering(id, month, province);
        if (recovering == null) {
            return GisCalculator.Withheld.NONE;
        }
        var withheld = year.answer(filing.request().withMonth(month).withRecovering(recovering))
                .month(month)
                .findWithheld()
                .orElse(GisCalculator.Withheld.NONE);
        adjustments.withheld(id, month, province, withheld);
        return withheld;
    }

    /**
     * The federal part withheld (OAS Act s. 18(a), 37(2.1)), out of the supplement, the Allowance and the pension, all
     * deposited gross: taken back out of the cash-flow account on the payment's day.
     */
    private static void setOff(
            List<HouseholdFlow.Scheduled> payments,
            Inputs inputs,
            LocalDate date,
            PersonId id,
            GisCalculator.Withheld withheld) {
        Money federal = withheld.supplement().plus(withheld.allowance()).plus(withheld.pension());
        if (federal.isPositive()) {
            payments.add(HouseholdFlow.BenefitSetOff.builder()
                    .date(date)
                    .amount(federal)
                    .fromAccountId(inputs.cashFlowAccountId())
                    .personId(id)
                    .build());
        }
    }

    private static GisRequest.PaidMonth paidMonth(GisCalculator.GisMonth gis, GisCalculator.Benefit benefit) {
        var allowance = switch (benefit) {
            case ALLOWANCE -> gis.findAllowance().orElse(AllowanceAmounts.NONE);
            case ALLOWANCE_FOR_THE_SURVIVOR -> gis.findSurvivorAllowance().orElse(AllowanceAmounts.NONE);
            case GIS, NONE -> AllowanceAmounts.NONE;
        };
        return GisRequest.PaidMonth.builder()
                .month(gis.month())
                .supplement(benefit == GisCalculator.Benefit.GIS ? gis.gis().total() : Money.ZERO)
                .allowance(allowance.total())
                .provincialSupplement(benefit == GisCalculator.Benefit.GIS ? gis.provincialSupplement() : Money.ZERO)
                .build();
    }

    /**
     * What a reassessment of the base year of the year's July-to-December months makes each person owe: the calculator
     * asked, for each request those months were paid on, with the base year's returns as reassessed (the person's and
     * their spouse's) and what was paid on the returns as they were (its paid), where either moved. The federal part
     * (OAS Act s. 18, 26, 37(1)) and the province's (its Act's) are recovered out of later payments or paid with the
     * next, by the store; none of it is owed with the tax balance.
     */
    @Override
    public Map<PersonId, BenefitOverpayments> overpaid(Inputs asPaid, Inputs asAssessed) {
        Year year = asAssessed.year();
        var paymentPeriod = BenefitYear.of(year.atMonth(Month.JULY));
        Year baseYear = paymentPeriod.baseYear();
        var incomes = asAssessed.baseYearIncomes();
        var adjustments = asAssessed.gisAdjustments();
        var gisYear = new GisYear(calculator::calculate);
        for (var person : asAssessed.people()) {
            var id = person.getId();
            var kept = adjustments.paidOnBaseYear(id, year);
            if (kept.isEmpty()) {
                continue;
            }
            var own = incomes.gisBaseCalendarYear(id, paymentPeriod).orElse(null);
            var spouse = asAssessed
                    .events()
                    .findSpouse(id, year)
                    .flatMap(s -> incomes.gisBaseCalendarYear(s, paymentPeriod))
                    .orElse(null);
            var federal = GisAdjustments.Federal.NONE;
            ProvincialGisSupplement.@Nullable Adjustment provincial = null;
            for (var paid : kept) {
                var request = paid.request();
                if (Objects.equals(own, request.findBaseYearReturn().orElse(null))
                        && Objects.equals(
                                spouse, request.findSpouseBaseYearReturn().orElse(null))) {
                    continue;
                }
                var overpaid = gisYear.answer(request.withBaseYearReturn(own)
                                .withSpouseBaseYearReturn(spouse)
                                .withPaid(GisRequest.Paid.onTheIncomesOf(request, paid.months())))
                        .overpaid();
                if (overpaid != null) {
                    federal = federal.plus(federal(overpaid));
                    provincial = plus(provincial, overpaid.provincialSupplement());
                }
            }
            adjustments.found(id, baseYear, federal);
            if (provincial != null) {
                adjustments.foundProvincially(id, baseYear, provincial);
            }
        }
        return Map.of();
    }

    /** Two requests' adjustments of the same half: their sums, by the first one's limits (the same base year's). */
    private static ProvincialGisSupplement.@Nullable Adjustment plus(
            ProvincialGisSupplement.@Nullable Adjustment sum, ProvincialGisSupplement.@Nullable Adjustment more) {
        if (sum == null || more == null) {
            return sum == null ? more : sum;
        }
        return sum.toBuilder()
                .payment(sum.payment().plus(more.payment()))
                .recovery(sum.recovery().plus(more.recovery()))
                .build();
    }

    private static GisAdjustments.Federal federal(GisCalculator.Overpaid overpaid) {
        var supplement = overpaid.supplement();
        var allowance = overpaid.allowance();
        return GisAdjustments.Federal.builder()
                .recovered(supplement
                        .deducted()
                        .plus(supplement.excess())
                        .plus(allowance.deducted())
                        .plus(allowance.excess()))
                .supplement(supplement.paid())
                .allowance(allowance.paid())
                .build();
    }

    /**
     * What a statement filed in the payment period's later half pays for its earlier half's months, paid with the
     * month's payment (GisStatements.Weighing).
     */
    private void payArrears(
            List<HouseholdFlow.Scheduled> payments,
            Inputs inputs,
            GisYear year,
            LocalDate date,
            PersonId id,
            GisFiling chosen) {
        var current = YearMonth.from(date);
        var arrears = Objects.requireNonNull(chosen.arrears());
        var month = chosen.response().month(current);
        var read = month.gisTables().plus(paymentDates.tablesUsed());
        inputs.deposit(payments, date, id, HouseholdFlow.Benefit.Program.GIS, arrears.gis(), read);
        inputs.deposit(payments, date, id, HouseholdFlow.Benefit.Program.GIS_TOP_UP, arrears.gisTopUp(), read);
        inputs.deposit(payments, date, id, HouseholdFlow.Benefit.Program.ALLOWANCE, arrears.allowance(), read);
        inputs.deposit(
                payments,
                date,
                id,
                HouseholdFlow.Benefit.Program.PROVINCIAL_GIS_SUPPLEMENT,
                arrears.provincialSupplement(),
                month.provincialTables().plus(paymentDates.tablesUsed()));
        year.paid.merge(
                GisYear.PersonMonth.of(id, current),
                arrears.gis().plus(arrears.gisTopUp()).plus(arrears.allowance()),
                Money::plus);
        year.receivedProvincially(id, current, arrears.provincialSupplement());
    }

    private static void allowance(
            List<HouseholdFlow.Scheduled> payments,
            Inputs inputs,
            LocalDate date,
            PersonId id,
            AllowanceAmounts allowance,
            TablesUsed read) {
        inputs.deposit(payments, date, id, HouseholdFlow.Benefit.Program.ALLOWANCE, allowance.total(), read);
    }
}
