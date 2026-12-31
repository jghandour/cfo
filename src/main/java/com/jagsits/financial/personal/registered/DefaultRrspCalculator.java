package com.jagsits.financial.personal.registered;

import static java.util.Collections.nCopies;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Schedule 7's deduction, the T1-OVP months, then each withdrawal and RRIF payment in date order (s. 146(8.3),
 * 146.3(5.1); the earliest premiums first, s. 146(8.5), 146.3(5.3)).
 */
@RequiredArgsConstructor
class DefaultRrspCalculator implements RrspCalculator {

    private final RrspRules rules;
    private final LumpSumWithholding withholding;
    private final ByProvince<ProvincialLumpSumWithholding> provinces;
    private final String engineVersion;

    @Override
    public RrspResponse calculate(RrspRequest request) {
        Year year = request.getYear();
        var wages = request.findWages()
                .map(InflationIndexRequest::index)
                .orElseGet(() -> InflationIndex.of(year, Rate.ZERO));
        var limit = deductionLimit(
                LimitInputs.builder()
                        .year(year)
                        .unusedRoom(request.getUnusedRoom())
                        .unusedContributions(request.getUnusedContributions())
                        .lastYearEarnedIncome(request.getLastYearEarnedIncome())
                        .lastYearPensionAdjustment(request.getLastYearPensionAdjustment())
                        .reversal(request.getPensionAdjustmentReversal())
                        .netPastService(request.getNetPastServicePensionAdjustment())
                        .build(),
                wages);
        var rawWithdrawals = request.getWithdrawals();
        List<RrspRequest.Withdrawal> sorted = rawWithdrawals.isEmpty()
                ? List.of()
                : rawWithdrawals.size() == 1
                        ? rawWithdrawals
                        : rawWithdrawals.stream()
                                .sorted(comparing(RrspRequest.Withdrawal::getDate))
                                .toList();
        var plans = RepaymentPlans.of(request, sorted, rules);
        var deduction = deduction(request, limit, plans);
        var nextYearLimit = deductionLimit(
                LimitInputs.builder()
                        .year(year.plusYears(1))
                        .unusedRoom(deduction.unusedRoom())
                        .unusedContributions(deduction.carriedForward())
                        .lastYearEarnedIncome(request.getEarnedIncome())
                        .lastYearPensionAdjustment(request.getPensionAdjustment())
                        .reversal(Money.ZERO)
                        .netPastService(Money.ZERO)
                        .build(),
                wages);
        var excess = excess(request, limit, deduction.deduction(), nextYearLimit.dollarLimit(), sorted, plans);
        var rrifs = request.getRrifs();
        var spousal = request.findSpousalPlans();
        if (sorted.isEmpty() && rrifs.isEmpty()) {
            Map<Year, Money> premiumsLeft = spousal.map(RrspRequest.SpousalPlans::getPremiums)
                    .filter(p -> !p.isEmpty())
                    .map(p -> (Map<Year, Money>) new TreeMap<>(p))
                    .orElse(Map.of());
            var attributionPeriods =
                    spousal.map(s -> attributionPeriods(year, s)).orElse(List.of());
            return RrspResponse.builder()
                    .engine(Engine.of(engineVersion, rules.tablesUsed()))
                    .year(year)
                    .deductionLimit(limit)
                    .deduction(deduction)
                    .nextYearDeductionLimit(nextYearLimit)
                    .excess(excess)
                    .withdrawals(List.of())
                    .rrifs(List.of())
                    .attributedToSpouse(Money.ZERO)
                    .spousalPremiumsLeft(premiumsLeft)
                    .spousalAttributionPeriods(attributionPeriods)
                    .homeBuyersPlan(plans.homeBuyersPlan())
                    .lifelongLearningPlan(plans.lifelongLearningPlan())
                    .build();
        }
        var pastMinimum = new ArrayList<List<Money>>(rrifs.size());
        var attributable = new ArrayList<Attributable>(sorted.size() + rrifs.size());
        for (int i = 0; i < sorted.size(); i++) {
            var w = sorted.get(i);
            if (!plans.withdrawals().get(i).income()) {
                continue; // s. 146(8.3): only what s. 146(8) includes
            }
            attributable.add(Attributable.builder()
                    .date(w.getDate())
                    .amount(w.getAmount())
                    .spousal(w.isSpousal())
                    .index(i)
                    .payment(-1)
                    .build());
        }
        for (int f = 0; f < rrifs.size(); f++) {
            var fund = rrifs.get(f);
            // The excess (box 24) and its withholding count what an earlier annuitant was paid of the fund's minimum
            // (Reg. 103(6)(d.1)); what's attributed counts only the person's own payments (s. 146.3(5.1)(c)(i)).
            pastMinimum.add(RrspSteps.pastMinimum(fund, fund.getPaidToEarlierAnnuitant()));
            var own = RrspSteps.pastMinimum(fund, Money.ZERO);
            for (int p = 0; p < own.size(); p++) {
                attributable.add(Attributable.builder()
                        .date(fund.getPayments().get(p).getDate())
                        .amount(own.get(p))
                        .spousal(fund.getPayments().get(p).isSpousal())
                        .index(f)
                        .payment(p)
                        .build());
            }
        }
        // In date order, an RRSP withdrawal before a RRIF payment on the same day (the request's order otherwise).
        attributable.sort(comparing(Attributable::date));
        var premiumsLeft = new TreeMap<Year, Money>();
        spousal.ifPresent(s -> premiumsLeft.putAll(s.getPremiums()));
        var attributionPeriods = spousal.map(s -> attributionPeriods(year, s)).orElse(List.of());
        var withdrawalsToSpouse = new ArrayList<>(nCopies(sorted.size(), Money.ZERO));
        var rrifToSpouse = new ArrayList<List<Money>>(rrifs.size());
        rrifs.forEach(fund ->
                rrifToSpouse.add(new ArrayList<>(nCopies(fund.getPayments().size(), Money.ZERO))));
        Money attributed = Money.ZERO;
        for (var a : attributable) {
            boolean attributes = a.spousal() && within(attributionPeriods, a.date());
            Money toSpouse = attributes ? attribute(premiumsLeft, a.amount()) : Money.ZERO;
            attributed = attributed.plus(toSpouse);
            if (a.payment() < 0) {
                withdrawalsToSpouse.set(a.index(), toSpouse);
            } else {
                rrifToSpouse.get(a.index()).set(a.payment(), toSpouse);
            }
        }
        var withdrawals = new ArrayList<WithdrawalResult>(sorted.size());
        boolean withheldOn = false;
        for (int i = 0; i < sorted.size(); i++) {
            var w = sorted.get(i);
            Money toSpouse = withdrawalsToSpouse.get(i);
            var treatment = plans.withdrawals().get(i);
            Money withheld = treatment.withheldOn() ? withheld(request, w.getAmount()) : Money.ZERO;
            withheldOn |= withheld.isPositive();
            withdrawals.add(WithdrawalResult.builder()
                    .date(w.getDate())
                    .amount(w.getAmount())
                    .homeBuyersPlanAmount(treatment.homeBuyersPlanAmount())
                    .lifelongLearningPlanAmount(treatment.lifelongLearningPlanAmount())
                    .withheld(withheld)
                    .attributedToSpouse(toSpouse)
                    .income(treatment.income() ? w.getAmount() : Money.ZERO)
                    .build());
        }
        var rrifResults = new ArrayList<RrifResult>(rrifs.size());
        if (!rrifs.isEmpty()) {
            var schedule = withholding.schedule(request.getProvince());
            for (int f = 0; f < rrifs.size(); f++) {
                var fund = rrifs.get(f);
                var fundPayments = fund.getPayments();
                var payments = new ArrayList<RrifPaymentResult>(fundPayments.size());
                Map<LocalDate, Money> takenByDate = fundPayments.size() > 1 ? new HashMap<>() : null;
                for (int p = 0; p < fundPayments.size(); p++) {
                    var payment = fundPayments.get(p);
                    Money past = pastMinimum.get(f).get(p);
                    Money toSpouse = rrifToSpouse.get(f).get(p);
                    withheldOn |= past.isPositive();
                    Money alreadyTaken =
                            takenByDate == null ? Money.ZERO : takenByDate.getOrDefault(payment.getDate(), Money.ZERO);
                    Money withheld = alreadyTaken.isPositive()
                            ? schedule.withTaken(alreadyTaken).on(past)
                            : schedule.on(past);
                    if (takenByDate != null && past.isPositive()) {
                        takenByDate.put(payment.getDate(), alreadyTaken.plus(past));
                    }
                    payments.add(RrifPaymentResult.builder()
                            .date(payment.getDate())
                            .amount(payment.getAmount())
                            .excessAmount(past)
                            .withheld(withheld)
                            .attributedToSpouse(toSpouse)
                            .income(payment.getAmount())
                            .build());
                }
                rrifResults.add(RrifResult.builder()
                        .minimumAmount(fund.getMinimumAmount())
                        .payments(payments)
                        .build());
            }
        }
        var tables =
                rules.tablesUsed().plus(withheldOn ? withholding.tablesUsed(request.getProvince()) : TablesUsed.NONE);
        return RrspResponse.builder()
                .engine(Engine.of(engineVersion, tables))
                .year(year)
                .deductionLimit(limit)
                .deduction(deduction)
                .nextYearDeductionLimit(nextYearLimit)
                .excess(excess)
                .withdrawals(withdrawals)
                .rrifs(rrifResults)
                .attributedToSpouse(attributed)
                .spousalPremiumsLeft(premiumsLeft)
                .spousalAttributionPeriods(attributionPeriods)
                .homeBuyersPlan(plans.homeBuyersPlan())
                .lifelongLearningPlan(plans.lifelongLearningPlan())
                .build();
    }

    @Builder(toBuilder = true)
    private record LimitInputs(
            Year year,
            Money unusedRoom,
            Money unusedContributions,
            RrspRequest.EarnedIncome lastYearEarnedIncome,
            Money lastYearPensionAdjustment,
            Money reversal,
            Money netPastService) {

        LimitInputs {
            requireNonNull(year);
            requireNonNull(unusedRoom);
            requireNonNull(unusedContributions);
            requireNonNull(lastYearEarnedIncome);
            requireNonNull(lastYearPensionAdjustment);
            requireNonNull(reversal);
            requireNonNull(netPastService);
        }
    }

    private DeductionLimit deductionLimit(LimitInputs inputs, InflationIndex wages) {
        Money dollarLimit = rules.dollarLimit(inputs.year(), wages);
        Money earned = RrspSteps.earnedIncome(inputs.lastYearEarnedIncome());
        Money newRoom =
                RrspSteps.newRoom(dollarLimit, rules.earnedIncomeRate(), earned, inputs.lastYearPensionAdjustment());
        Money limit =
                RrspSteps.deductionLimit(inputs.unusedRoom(), newRoom, inputs.reversal(), inputs.netPastService());
        Money availableContributionRoom = limit.minus(inputs.unusedContributions());
        return DeductionLimit.builder()
                .lastYearEarnedIncome(earned)
                .dollarLimit(dollarLimit)
                .newRoom(newRoom)
                .limit(limit)
                .availableContributionRoom(availableContributionRoom)
                // A + R − C, unfloored (T4040 Chart 3 line 44 less line 45): s. 257 floors the limit, not the room.
                .openingRoom(inputs.unusedRoom()
                        .plus(inputs.reversal())
                        .minus(inputs.netPastService())
                        .minus(inputs.unusedContributions()))
                .build();
    }

    /**
     * s. 146(5)(a), (b): the parts designated as repayments and those repaying an excluded withdrawal aren't premiums
     * (s. 146(1) "premium"), nor are the parts
     * withdrawn as eligible amounts within 90 days deductible ((a)(iv.1), (5.1)(a)(iv)). A payment's designation is
     * taken from what of it wasn't withdrawn within 90 days first, so the two overlap only past it.
     */
    private static Deduction deduction(RrspRequest request, DeductionLimit limit, RepaymentPlans.PlansYear plans) {
        var contributions = request.getContributions();
        var afterYear = request.getContributionsAfterYear();
        var designated = plans.designatedParts();
        Money withdrawnWithin90Days = Money.ZERO;
        Money premiums = Money.ZERO;
        int idx = 0;
        for (int i = 0; i < contributions.size(); i++, idx++) {
            var c = contributions.get(i);
            Money rest = premiumPart(c, designated.get(idx));
            Money within90 = c.getWithdrawnWithin90Days().min(rest);
            withdrawnWithin90Days = withdrawnWithin90Days.plus(within90);
            premiums = premiums.plus(rest.minus(within90));
        }
        for (int i = 0; i < afterYear.size(); i++, idx++) {
            var c = afterYear.get(i);
            Money rest = premiumPart(c, designated.get(idx));
            Money within90 = c.getWithdrawnWithin90Days().min(rest);
            withdrawnWithin90Days = withdrawnWithin90Days.plus(within90);
            premiums = premiums.plus(rest.minus(within90));
        }
        Money repayments = plans.repayments();
        // A first-60-days payment given on last year's return is in the unused contributions: its part designated this
        // year comes off them.
        Money reportedDesignated = Money.ZERO;
        for (int i = idx; i < designated.size(); i++) {
            reportedDesignated = reportedDesignated.plus(designated.get(i));
        }
        Money available = premiums.plus(request.getUnusedContributions())
                .minus(reportedDesignated)
                .atLeastZero();
        Money prpp = prppEmployerContributions(request);
        Money deductible = RrspSteps.deductible(available, limit.limit(), prpp);
        Money deduction = request.findDeduction().map(deductible::min).orElse(deductible);
        return Deduction.builder()
                .withdrawnWithin90Days(withdrawnWithin90Days)
                .repayments(repayments)
                .contributionsAvailable(available)
                .deductible(deductible)
                .deduction(deduction)
                .carriedForward(available.minus(deduction))
                .unusedRoom(RrspSteps.unusedRoom(
                        request.getUnusedRoom(),
                        limit.newRoom(),
                        request.getPensionAdjustmentReversal(),
                        request.getNetPastServicePensionAdjustment(),
                        deduction,
                        prpp))
                .build();
    }

    /**
     * s. 146(1) "premium": "does not include a repayment to which paragraph (b) or (d) of the definition excluded
     * withdrawal in subsection 146.01(1), or paragraph (b) of the definition excluded withdrawal in subsection 146.02(1),
     * applies or an amount that is designated under subsection 146.01(3) or 146.02(3)".
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "146(1) \"premium\"", name = "Premium")
    private static Money premiumPart(RrspRequest.Contribution c, Money designated) {
        return c.getAmount()
                .minus(designated)
                .minus(c.getExcludedWithdrawalRepayment())
                .atLeastZero();
    }

    private static Money prppEmployerContributions(RrspRequest request) {
        var prpp = request.getPrppEmployerContributions();
        if (prpp.isEmpty()) {
            return Money.ZERO;
        }
        Money total = Money.ZERO;
        for (int i = 0; i < prpp.size(); i++) {
            total = total.plus(prpp.get(i).getAmount());
        }
        return total;
    }

    /**
     * Each month's undeducted premiums at its end (H, with the year's premiums paid by then, I: its contributions,
     * those of its first 60 days given on last year's return but for what was deducted there, and an employer's PRPP
     * contributions; less what was received out of the plans as income by then, J) against A + B + R + C and the
     * month's group plan amount, D, from the qualifying group plan amounts in I by then.
     */
    private ExcessContributions excess(
            RrspRequest request,
            DeductionLimit limit,
            Money deduction,
            Money nextYearDollarLimit,
            List<RrspRequest.Withdrawal> sorted,
            RepaymentPlans.PlansYear plans) {
        Year year = request.getYear();
        Money buffer = RrspSteps.buffer(
                request.getBirthDate(), rules.overContributionBufferAge(), year, rules.overContributionBuffer());
        Money roomBeforeBuffer =
                request.getUnusedRoom().plus(limit.newRoom()).plus(request.getPensionAdjustmentReversal());
        Money allowed = roomBeforeBuffer.plus(buffer);
        @Nullable Money[] paid = null;
        @Nullable Money[] group = null;
        // s. 146(1) "premium": the parts designated or repaying an excluded withdrawal aren't premiums; nor, for I, the
        // parts withdrawn within 90 days (s. 204.2(1.2) I(a)(vi)).
        var contributions = request.getContributions();
        for (int i = 0; i < contributions.size(); i++) {
            var c = contributions.get(i);
            Money rest = premiumPart(c, plans.designatedParts().get(i));
            Money premium = rest.minus(c.getWithdrawnWithin90Days().min(rest));
            int m = c.getDate().getMonthValue() - 1;
            paid = addMonth(paid, m, premium);
            if (c.isQualifyingGroupPlan()) {
                group = addMonth(group, m, premium);
            }
        }
        var prppList = request.getPrppEmployerContributions();
        for (int i = 0; i < prppList.size(); i++) {
            var c = prppList.get(i);
            int m = c.getDate().getMonthValue() - 1;
            paid = addMonth(paid, m, c.getAmount());
            if (c.isQualifyingGroupPlan()) {
                group = addMonth(group, m, c.getAmount());
            }
        }
        var reported = request.getContributionsReportedLastYear();
        int firstReported = plans.designatedParts().size() - reported.size();
        for (int i = 0; i < reported.size(); i++) {
            var c = reported.get(i);
            // Neither deducted nor designated for last year, nor designated this year, nor an excluded withdrawal's
            // repayment: a premium (s. 146(1) "premium").
            Money premium = c.getAmount()
                    .minus(c.getDeductedLastYear())
                    .minus(c.getDesignatedLastYear())
                    .minus(plans.designatedParts().get(firstReported + i))
                    .minus(c.getExcludedWithdrawalRepayment())
                    .atLeastZero();
            int m = c.getDate().getMonthValue() - 1;
            paid = addMonth(paid, m, premium);
            if (c.isQualifyingGroupPlan()) {
                group = addMonth(group, m, premium);
            }
        }
        @Nullable Money[] received = null;
        for (int i = 0; i < sorted.size(); i++) {
            if (plans.withdrawals().get(i).income()) {
                var w = sorted.get(i);
                received = addMonth(received, w.getDate().getMonthValue() - 1, w.getAmount());
            }
        }
        // J(a)(ii): what s. 146.01(4) to (6) and s. 146.02(4) to (6) include, at any time in the year.
        if (!plans.included().isZero()) {
            received = addMonth(received, 0, plans.included());
        }
        var rrifs = request.getRrifs();
        for (int f = 0; f < rrifs.size(); f++) {
            var rrifPayments = rrifs.get(f).getPayments();
            for (int p = 0; p < rrifPayments.size(); p++) {
                var payment = rrifPayments.get(p);
                received = addMonth(received, payment.getDate().getMonthValue() - 1, payment.getAmount());
            }
        }
        var otherIncome = request.getOtherIncomeReceived();
        for (int i = 0; i < otherIncome.size(); i++) {
            var p = otherIncome.get(i);
            received = addMonth(received, p.getDate().getMonthValue() - 1, p.getAmount());
        }
        @Nullable Money[] transitionalReceived = null;
        var transList = request.getTransitionalPremiumsReceived();
        for (int i = 0; i < transList.size(); i++) {
            var p = transList.get(i);
            transitionalReceived = addMonth(transitionalReceived, p.getDate().getMonthValue() - 1, p.getAmount());
        }
        boolean transitional = Year.from(request.getBirthDate().plusYears(rules.overContributionBufferAge()))
                .isBefore(rules.transitionalAmountBufferAgeBefore());
        Money transitionalPremiums = request.getTransitionalPremiums();
        Money premiums = request.findUndeductedPremiums().orElse(request.getUnusedContributions());
        Money groupPaid = Money.ZERO;
        Money groupPlanAmount = Money.ZERO;
        var death = request.findDateOfDeath().orElse(null);
        var months = new ArrayList<ExcessMonth.ExcessMonthBuilder>(12);
        var excesses = new ArrayList<Money>(12);
        for (int m = 0; m < 12; m++) {
            if (paid != null && paid[m] != null) {
                premiums = premiums.plus(paid[m]);
            }
            if (received != null && received[m] != null) {
                premiums = premiums.minus(received[m]);
            }
            if (group != null && group[m] != null) {
                groupPaid = groupPaid.plus(group[m]);
            }
            if (transitionalReceived != null && transitionalReceived[m] != null) {
                transitionalPremiums =
                        transitionalPremiums.minus(transitionalReceived[m]).atLeastZero();
            }
            Money transitionalAmount = transitional
                    ? RrspSteps.transitionalAmount(transitionalPremiums, allowed, rules.transitionalAmountMaximum())
                    : Money.ZERO;
            Money withE = allowed.plus(transitionalAmount);
            groupPlanAmount = RrspSteps.groupPlanAmount(
                    groupPaid.min(nextYearDollarLimit),
                    roomBeforeBuffer,
                    request.getGroupPlanAmountLastYear(),
                    RrspSteps.cumulativeExcess(premiums, withE));
            var yearMonth = year.atMonth(m + 1);
            // s. 204.1(2.1): "Where, at the end of any month ... an individual has a cumulative excess amount"; once
            // the individual has died (on or before the month's last day), no living individual holds an excess at the
            // month's end.
            boolean aliveAtMonthEnd = death == null || yearMonth.atEndOfMonth().isBefore(death);
            Money excess =
                    aliveAtMonthEnd ? RrspSteps.cumulativeExcess(premiums, withE.plus(groupPlanAmount)) : Money.ZERO;
            excesses.add(excess);
            months.add(ExcessMonth.builder()
                    .month(yearMonth)
                    .undeductedPremiums(premiums)
                    .allowed(allowed)
                    .groupPlanAmount(groupPlanAmount)
                    .transitionalAmount(transitionalAmount)
                    .excess(excess));
        }
        // T1-OVP line 6: line 4's total times the 1% rate, worked once, at the cent; each month's shown at the cent.
        var excessTax = MonthlyExcessTax.of(
                excesses, rules.overContributionTaxPerMonthRate(), MonthlyExcessTax.YearTax.ON_THE_TOTAL);
        var builtMonths = new ArrayList<ExcessMonth>(12);
        var taxByMonth = excessTax.tax();
        for (int i = 0; i < 12; i++) {
            builtMonths.add(months.get(i).tax(taxByMonth.get(i)).build());
        }
        return ExcessContributions.builder()
                .buffer(buffer)
                .months(builtMonths)
                .subjectToTax(excessTax.totalExcess())
                .tax(excessTax.yearTax())
                .undeductedPremiumsCarriedForward(RrspSteps.undeductedPremiumsCarriedForward(
                        premiums, deduction, prppEmployerContributions(request)))
                .groupPlanAmountCarriedForward(groupPlanAmount)
                .build();
    }

    /** Adds {@code amount} to month {@code m} (0-based), allocating the 12-slot array lazily on first entry. */
    private static @Nullable Money[] addMonth(@Nullable Money @Nullable [] byMonth, int m, Money amount) {
        if (byMonth == null) {
            byMonth = new Money[12];
        }
        Money existing = byMonth[m];
        byMonth[m] = existing == null ? amount : existing.plus(amount);
        return byMonth;
    }

    /**
     * The year but the times they aren't spouses or are living separate and apart by reason of the breakdown (s.
     * 146(8.3), 146.3(5.1): "the taxpayer's spouse", "at that time") and those either is a non-resident (s.
     * 146(8.7)(b), 146.3(5.5)(b)); none in the year the contributing spouse dies (s. 146(8.7)(a)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "146(8.7)", name = "Where subsection (8.3) does not apply")
    @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(5.5)", name = "Where subsection (5.1) does not apply")
    private static List<DatePeriod> attributionPeriods(Year year, RrspRequest.SpousalPlans spousal) {
        if (spousal.isContributorDiesInYear()) {
            return List.of();
        }
        var excluded = Stream.concat(
                        spousal.getSeparateAndApartPeriods().stream(), spousal.getNonResidentPeriods().stream())
                .sorted(comparing(DatePeriod::getFrom))
                .toList();
        LocalDate end = year.plusYears(1).atDay(1);
        var periods = new ArrayList<DatePeriod>();
        LocalDate from = year.atDay(1);
        for (var out : excluded) {
            if (out.getFrom().isAfter(from) && from.isBefore(end)) {
                periods.add(DatePeriod.builder()
                        .from(from)
                        .to(out.getFrom().isBefore(end) ? out.getFrom() : end)
                        .build());
            }
            if (out.getTo().isAfter(from)) {
                from = out.getTo();
            }
        }
        if (from.isBefore(end)) {
            periods.add(DatePeriod.builder().from(from).to(end).build());
        }
        return periods;
    }

    private static boolean within(List<DatePeriod> periods, LocalDate day) {
        return periods.stream().anyMatch(p -> !day.isBefore(p.getFrom()) && day.isBefore(p.getTo()));
    }

    @Statute(act = Act.INCOME_TAX_ACT, section = "146(8.5)", name = "Ordering of spousal plan premiums")
    @Statute(act = Act.INCOME_TAX_ACT, section = "146.3(5.3)", name = "Ordering of spousal fund premiums")
    private static Money attribute(Map<Year, Money> premiumsLeft, Money amount) {
        Money remaining = amount;
        for (var entry : premiumsLeft.entrySet()) {
            Money take = entry.getValue().min(remaining);
            entry.setValue(entry.getValue().minus(take));
            remaining = remaining.minus(take);
        }
        return amount.minus(remaining);
    }

    /** Written to the cent, half up, as the slip's box has it (T4RSP box 30, T4RIF box 28). */
    private Money withheld(RrspRequest request, Money lumpSum) {
        return withholding.schedule(request.getProvince()).on(lumpSum);
    }

    /**
     * A withdrawal or RRIF payment (its part past the fund's minimum amount) that s. 146(8.3) or 146.3(5.1) may
     * attribute.
     *
     * @param index   the withdrawal's place among them in date order, or the RRIF's in the request
     * @param payment the payment's in its RRIF; -1 for a withdrawal
     */
    @Builder(toBuilder = true)
    private record Attributable(LocalDate date, Money amount, boolean spousal, int index, int payment) {

        private Attributable {
            requireNonNull(date);
            requireNonNull(amount);
        }
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return provinces.all().stream()
                .map(ProvincialLumpSumWithholding::tablesUsed)
                .reduce(rules.tablesUsed(), TablesUsed::plus);
    }
}
