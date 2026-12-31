package com.jagsits.financial.personal.registered;

import static java.util.Collections.nCopies;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.personal.registered.RrspCalculator.HomeBuyersPlanResult;
import com.jagsits.financial.personal.registered.RrspCalculator.LifelongLearningPlanResult;
import com.jagsits.financial.personal.registered.RrspRequest.DesignatedPerson;
import com.jagsits.financial.personal.registered.RrspRequest.HomeBuyersPlanWithdrawal;
import com.jagsits.financial.personal.registered.RrspRequest.LifelongLearningPlanWithdrawal;
import com.jagsits.financial.personal.registered.RrspRequest.Withdrawal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The Home Buyers' Plan's and the Lifelong Learning Plan's year (s. 146.01, 146.02): which withdrawals are eligible
 * amounts or excluded withdrawals, and so no income (s. 146(8)), which are withheld on (Reg. 104(3), 104.1(1)), the
 * repayments designated, the income each plan includes and the balances left.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class RepaymentPlans {

    private final RrspRequest request;
    private final List<Withdrawal> sorted;
    private final List<RrspRequest.Contribution> payments;

    /**
     * A withdrawal as the plans treat it.
     *
     * @param income     an ordinary benefit (s. 146(8)): neither an eligible amount nor an excluded withdrawal
     * @param withheldOn no certificate under Reg. 104(3) or 104.1(1) frees it
     */
    @Builder(toBuilder = true)
    record Treatment(Money homeBuyersPlanAmount, Money lifelongLearningPlanAmount, boolean income, boolean withheldOn) {

        static final Treatment ORDINARY = Treatment.builder()
                .homeBuyersPlanAmount(Money.ZERO)
                .lifelongLearningPlanAmount(Money.ZERO)
                .income(true)
                .withheldOn(true)
                .build();
    }

    /**
     * @param withdrawals by the withdrawals' index, as the calculator orders them
     * @param designatedParts by the index of the year's contributions, then those of the 60 days after, then those
     *                        given on last year's return (designable): what of each is designated, no premium
     * @param repayments  Schedule 7 line 9: the two designations
     * @param included    what s. 146.01(4) to (6) and s. 146.02(4) to (6) include (s. 204.2(1.2) J(a)(ii))
     */
    @Builder
    record PlansYear(
            List<Treatment> withdrawals,
            List<Money> designatedParts,
            @Nullable HomeBuyersPlanResult homeBuyersPlan,
            @Nullable LifelongLearningPlanResult lifelongLearningPlan,
            Money repayments,
            Money included) {

        PlansYear {
            withdrawals = List.copyOf(withdrawals);
            designatedParts = List.copyOf(designatedParts);
        }
    }

    /**
     * @param result      the plan's year; none: the person has no such plan this year
     * @param treatments  the year's withdrawals the plan treats, by the withdrawals' index
     * @param designated  Schedule 7 line 9's part for the plan
     * @param included    what the plan includes in the year (s. 204.2(1.2) J(a)(ii))
     */
    @Builder
    private record Plan<R>(@Nullable R result, Map<Integer, Treatment> treatments, Money designated, Money included) {

        Plan {
            treatments = Maps.copyOf(treatments);
        }

        static <R> Plan<R> absent(Map<Integer, Treatment> treatments) {
            return Plan.<R>builder()
                    .treatments(treatments)
                    .designated(Money.ZERO)
                    .included(Money.ZERO)
                    .build();
        }
    }

    static PlansYear of(RrspRequest request, List<Withdrawal> sorted, RrspRules rules) {
        var payments = designable(request);
        if (noPlans(request, sorted)) {
            return unaffected(sorted, payments);
        }
        return new RepaymentPlans(request, sorted, payments).calculate(rules);
    }

    private PlansYear calculate(RrspRules rules) {
        var hbp = homeBuyersPlan(rules.homeBuyersPlan());
        var llp = lifelongLearningPlan(rules.lifelongLearningPlan());
        return PlansYear.builder()
                .withdrawals(treatments(sorted.size(), hbp, llp))
                .designatedParts(designatedParts(payments, hbp.designated(), llp.designated()))
                .homeBuyersPlan(hbp.result())
                .lifelongLearningPlan(llp.result())
                .repayments(hbp.designated().plus(llp.designated()))
                .included(hbp.included().plus(llp.included()))
                .build();
    }

    private static boolean noPlans(RrspRequest request, List<Withdrawal> sorted) {
        return request.findHomeBuyersPlan().isEmpty()
                && request.findLifelongLearningPlan().isEmpty()
                && sorted.stream().allMatch(w -> w.getType() == Withdrawal.Type.ORDINARY);
    }

    private static PlansYear unaffected(List<Withdrawal> sorted, List<RrspRequest.Contribution> payments) {
        return PlansYear.builder()
                .withdrawals(nCopies(sorted.size(), Treatment.ORDINARY))
                .designatedParts(nCopies(payments.size(), Money.ZERO))
                .repayments(Money.ZERO)
                .included(Money.ZERO)
                .build();
    }

    /** Each withdrawal as the plan that treats it says; any other is an ordinary benefit. */
    private static List<Treatment> treatments(int withdrawals, Plan<?> hbp, Plan<?> llp) {
        return IntStream.range(0, withdrawals)
                .mapToObj(i -> hbp.treatments().getOrDefault(i, llp.treatments().getOrDefault(i, Treatment.ORDINARY)))
                .toList();
    }

    /** Each payment's part as the request designates it, the earliest payments' kept where the balance cuts them. */
    private static List<Money> designatedParts(
            List<RrspRequest.Contribution> payments, Money hbpDesignated, Money llpDesignated) {
        var parts = new ArrayList<>(nCopies(payments.size(), Money.ZERO));
        var byDate = IntStream.range(0, payments.size())
                .boxed()
                .sorted(comparing(i -> payments.get(i).getDate()))
                .toList();
        Money hbpParts = hbpDesignated;
        Money llpParts = llpDesignated;
        for (int i : byDate) {
            var c = payments.get(i);
            Money h = c.getHomeBuyersPlanRepayment().min(hbpParts);
            Money l = c.getLifelongLearningPlanRepayment().min(llpParts);
            hbpParts = hbpParts.minus(h);
            llpParts = llpParts.minus(l);
            parts.set(i, h.plus(l));
        }
        return parts;
    }

    /**
     * s. 146.01: each withdrawal's treatment, the completion date, the instalment and what the year's departure or
     * death includes.
     */
    private Plan<HomeBuyersPlanResult> homeBuyersPlan(RrspRules.HomeBuyersPlan law) {
        var before = request.findHomeBuyersPlan();
        var period = before.map(p ->
                        Period.of(p.getEligibleAmountsReceived(), p.getRepaymentsDesignated(), p.getAmountsIncluded()))
                .orElse(Period.NONE);
        return new HbpPlan(law, period).evaluate(before.orElse(null));
    }

    @RequiredArgsConstructor
    private final class HbpPlan {

        private final RrspRules.HomeBuyersPlan law;
        private final Period period;

        private Plan<HomeBuyersPlanResult> evaluate(RrspRequest.@Nullable HomeBuyersPlan before) {
            RrspRequest.@Nullable Payment atSpousesDeath = before == null
                    ? null
                    : before.findEligibleAmountAtSpousesDeath().orElse(null);
            // s. 146.01(2)(d) deems a January amount received at the end of the year before only where the open period
            // began then ((i) read at that time).
            boolean openedLastYear = period.open()
                    && requireNonNull(before)
                            .getParticipationPeriodStart()
                            .equals(request.getYear().minusYears(1));
            var receipts = hbpWithdrawals(atSpousesDeath, openedLastYear);
            Money fromSpouse = atSpousesDeath == null ? Money.ZERO : atSpousesDeath.getAmount();
            // An amount deemed received last year joins a period open then, so none is where no period is open.
            if (!period.open() && !receipts.received().isPositive() && !fromSpouse.isPositive()) {
                return Plan.absent(receipts.treatments());
            }
            var result = hbpResult(before, receipts, fromSpouse);
            return Plan.<HomeBuyersPlanResult>builder()
                    .result(result)
                    .treatments(receipts.treatments())
                    .designated(result.designatedRepayment())
                    .included(result.shortfall().plus(result.departureIncome()).plus(result.deathIncome()))
                    .build();
        }

        private HomeBuyersPlanResult hbpResult(
                RrspRequest.@Nullable HomeBuyersPlan before, HbpReceipts receipts, Money fromSpouse) {
            LocalDate completionDate = hbpCompletionDate(before, period, receipts, fromSpouse, law, request.getYear());
            Money precedingYears = period.a().plus(receipts.deemedLastYear());
            Money all = precedingYears.plus(receipts.received()).plus(fromSpouse);
            Money designation = designation(payments, RrspRequest.Contribution::getHomeBuyersPlanRepayment)
                    .min(balance(all, period.b(), period.c()));
            var instalment = hbpInstalment(request, law, completionDate, period, precedingYears, designation);
            var leaving = leaving(
                    all,
                    period,
                    designation,
                    RrspRequest.Contribution::getHomeBuyersPlanRepayment,
                    law.getDepartureRepaymentDays(),
                    before != null && before.isSpouseElects());
            return HomeBuyersPlanResult.builder()
                    .eligibleAmounts(receipts.received().plus(receipts.deemedLastYear()))
                    .completionDate(completionDate)
                    .repaymentYears(instalment.repaymentYears())
                    .minimumRepayment(instalment.formula().minimum())
                    .designatedRepayment(designation)
                    .shortfall(instalment.formula().included())
                    .departureIncome(leaving.departureIncome())
                    .deathIncome(leaving.deathIncome())
                    .deemedReceivedBySpouse(leaving.deemedReceivedBySpouse())
                    .balanceAtYearEnd(
                            leaving.balanceAtYearEnd(instalment.formula().included()))
                    .build();
        }

        /**
         * The year's HBP withdrawals, each an eligible amount, one deemed received at the end of the year before, an
         * excluded withdrawal or income (s. 146.01(1), (2)(d); s. 146(8)), and whether it is withheld on (Reg. 104(3)).
         */
        private HbpReceipts hbpWithdrawals(RrspRequest.@Nullable Payment atSpousesDeath, boolean openedLastYear) {
            var withdrawals = hbpConditions(request, sorted, law, period, openedLastYear);
            Money fromSpouse = atSpousesDeath == null ? Money.ZERO : atSpousesDeath.getAmount();
            var regular = regularEligibleAmounts(withdrawals, fromSpouse, period, law);
            var deemed = deemedLastYear(request, withdrawals, period, law);
            Money regularTotal = fromSpouse.plus(amounts(withdrawals, regular));
            Money deemedTotal = period.a().plus(amounts(withdrawals, deemed));
            var excluded = excludedWithdrawals(withdrawals, regular, deemed, regularTotal, deemedTotal);
            return HbpReceipts.builder()
                    .received(amounts(withdrawals, regular))
                    .deemedLastYear(amounts(withdrawals, deemed))
                    .ownBeforeDeath(withdrawals.stream()
                            .anyMatch(w -> regular.contains(w.index())
                                    && atSpousesDeath != null
                                    && w.date().isBefore(atSpousesDeath.getDate())))
                    .treatments(withdrawals.stream()
                            .collect(Collectors.toMap(
                                    HbpWithdrawal::index,
                                    w -> hbpTreatment(
                                            w,
                                            regular.contains(w.index()) || deemed.contains(w.index()),
                                            excluded.contains(w.index())))))
                    .build();
        }

        /**
         * "excluded withdrawal" (b): eligible but for (c) and (g) (including a January amount deemed received at the end
         * of the year before under s. 146.01(2)(d)), received while resident, repaid in time.
         */
        private Set<Integer> excludedWithdrawals(
                List<HbpWithdrawal> withdrawals,
                Set<Integer> regular,
                Set<Integer> deemed,
                Money regularTotal,
                Money deemedTotal) {
            var candidates = withdrawals.stream()
                    .filter(w -> !regular.contains(w.index())
                            && !deemed.contains(w.index())
                            && w.repaidAsExcludedWithdrawal()
                            && w.conditions()
                            && w.residentAt());
            if (!period.open()) {
                return withinYearLimit(candidates.toList(), regularTotal, law, HbpWithdrawal::date);
            }
            LocalDate endOfLastYear = Years.lastDay(request.getYear().minusYears(1));
            return withinYearLimit(
                    candidates.filter(HbpWithdrawal::january).toList(), deemedTotal, law, _ -> endOfLastYear);
        }
    }

    /** "regular eligible amount" (a) to (i) (and the supplemental's): none while a period is open ((i)). */
    private static Set<Integer> regularEligibleAmounts(
            List<HbpWithdrawal> withdrawals, Money fromSpouse, Period period, RrspRules.HomeBuyersPlan law) {
        return withinYearLimit(
                withdrawals.stream()
                        .filter(w -> w.allButYearLimit() && !period.open()) // (i)
                        .toList(),
                fromSpouse,
                law,
                HbpWithdrawal::date);
    }

    /**
     * s. 146.01(2)(d): a January amount of the year after the period opened, its limit that of the year's end before;
     * the period being open, it is no regular eligible amount of this year's ((i)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(2)", name = "Special rules")
    private static Set<Integer> deemedLastYear(
            RrspRequest request, List<HbpWithdrawal> withdrawals, Period period, RrspRules.HomeBuyersPlan law) {
        LocalDate endOfLastYear = Years.lastDay(request.getYear().minusYears(1));
        return withinYearLimit(
                withdrawals.stream()
                        .filter(w -> w.january() && w.allButYearLimit())
                        .toList(),
                period.a(),
                law,
                _ -> endOfLastYear);
    }

    private static Treatment hbpTreatment(HbpWithdrawal w, boolean eligibleOrDeemed, boolean excluded) {
        return Treatment.builder()
                .homeBuyersPlanAmount(eligibleOrDeemed ? w.amount() : Money.ZERO)
                .lifelongLearningPlanAmount(Money.ZERO)
                .income(!eligibleOrDeemed && !excluded)
                .withheldOn(w.withheldOn())
                .build();
    }

    private static Money amounts(List<HbpWithdrawal> withdrawals, Set<Integer> indexes) {
        return Money.sum(withdrawals.stream()
                .filter(w -> indexes.contains(w.index()))
                .map(HbpWithdrawal::amount)
                .toList());
    }

    /**
     * An HBP withdrawal against "regular eligible amount"'s conditions but the year's limit (h) and the balance (i).
     *
     * @param index      the withdrawal's, as the calculator orders them
     * @param conditions (b), (d), (e) and (f)
     * @param acquired   (c)
     * @param resident   (g)
     * @param residentAt resident in Canada when received ("excluded withdrawal" (b))
     * @param january    a January amount s. 146.01(2)(d) may deem received at the end of the year before
     */
    @Builder
    private record HbpWithdrawal(
            int index,
            LocalDate date,
            Money amount,
            boolean conditions,
            boolean acquired,
            boolean resident,
            boolean residentAt,
            boolean january,
            boolean repaidAsExcludedWithdrawal,
            boolean withheldOn) {

        boolean allButYearLimit() {
            return conditions && acquired && resident;
        }
    }

    private static List<HbpWithdrawal> hbpConditions(
            RrspRequest request,
            List<Withdrawal> sorted,
            RrspRules.HomeBuyersPlan law,
            Period period,
            boolean openedLastYear) {
        Year year = request.getYear();
        LocalDate endOfLastYear = Years.lastDay(year.minusYears(1));
        var death = request.findDateOfDeath();
        var departure = request.findDepartureFromCanada();
        var withdrawals = new ArrayList<HbpWithdrawal>();
        Money certified = Money.ZERO;
        for (int i = 0; i < sorted.size(); i++) {
            if (!(sorted.get(i) instanceof HomeBuyersPlanWithdrawal w)) {
                continue;
            }
            LocalDate date = w.getDate();
            var on = w.findQualifyingHomeAcquired();
            boolean january = openedLastYear && date.getMonth() == Month.JANUARY;
            LocalDate completesOn = law.completionDateFor(january ? year.minusYears(1) : year);
            // (c): acquired before the completion date, or dead before the end of its year: a death in the year is
            // before it, the completion date being in the year or the next.
            boolean acquired = death.isPresent()
                    || (!w.isQualifyingHomeNotAcquired()
                            && on.map(day -> day.isBefore(completesOn)).orElse(true));
            boolean residentAt = departure.map(date::isBefore).orElse(true);
            // (g): resident at it where the home came first, else from it to the acquisition or the death; the year's
            // departure is never after the death, and on the day of the death comes first.
            boolean resident = residentAt
                    && (on.map(date::isAfter).orElse(false)
                            || departure.isEmpty()
                            || on.map(day -> !day.isAfter(departure.get())).orElse(!w.isQualifyingHomeNotAcquired()));
            // (d): acquired not more than 30 days before it.
            boolean ownedBefore = on.map(day -> day.isBefore(date.minusDays(law.getAcquiredBeforeDays())))
                    .orElse(false);
            // Reg. 104(3), what the T1036 certifies: (a) the agreement, (b) the intent, (c) the home not owned before
            // (question 5: more than 30 days before), (d) residence, (e) within the limit for the home ("such payments"
            // only, i.e. certified ones, with the prior year's eligible amounts for a January continuation), (f) a
            // qualifying homebuyer (or a disabled person), (g) no balance from an earlier year (T1036 Part A Q3b
            // permits a January continuation of last year's participation).
            Money certifiedTotal =
                    (january ? period.a() : Money.ZERO).plus(certified).plus(w.getAmount());
            boolean overLimit = certifiedTotal.isGreaterThan(law.maxWithdrawal(january ? endOfLastYear : date));
            boolean withheldOn = !w.isWrittenAgreement()
                    || !w.isPrincipalPlaceOfResidence()
                    || ownedBefore
                    || !residentAt
                    || overLimit
                    || (!w.isSpecifiedDisabledPerson() && w.isOwnerOccupiedHome())
                    || (period.open() && !january);
            if (!withheldOn) {
                certified = certified.plus(w.getAmount());
            }
            boolean conditions = w.isPrincipalPlaceOfResidence() // (a)
                    && w.isWrittenAgreement() // (b)
                    && !ownedBefore // (d)
                    && (w.isSpecifiedDisabledPerson() || !w.isOwnerOccupiedHome()); // (e), (f)
            withdrawals.add(HbpWithdrawal.builder()
                    .index(i)
                    .date(date)
                    .amount(w.getAmount())
                    .conditions(conditions)
                    .acquired(acquired)
                    .resident(resident)
                    .residentAt(residentAt)
                    .january(january)
                    .repaidAsExcludedWithdrawal(w.isRepaidAsExcludedWithdrawal())
                    .withheldOn(withheldOn)
                    .build());
        }
        return withdrawals;
    }

    /**
     * "regular eligible amount" (h), "supplemental eligible amount" (g): the amount with "all other eligible amounts
     * received ... in the calendar year" within the limit of the amount's own day, the others counted whatever their
     * day, the amount deemed received at a spouse's death among them (s. 146.01(7)(b)), so in {@code counted}. Each
     * amount's answer turns on the others', so the words can admit more than one consistent set; the convention is date
     * order: the amounts are taken in date order while the total stays within each one's limit, then any taken whose
     * own day's limit is below the total reached is dropped for good (the limit rose in 2019 and 2024), and the rest
     * taken again, until none is dropped.
     */
    private static Set<Integer> withinYearLimit(
            List<HbpWithdrawal> candidates,
            Money counted,
            RrspRules.HomeBuyersPlan law,
            Function<HbpWithdrawal, LocalDate> limitDay) {
        var dropped = new HashSet<Integer>();
        while (true) {
            var taken = new ArrayList<HbpWithdrawal>();
            Money total = counted;
            for (var w : candidates) {
                if (!dropped.contains(w.index())
                        && !total.plus(w.amount()).isGreaterThan(law.maxWithdrawal(limitDay.apply(w)))) {
                    taken.add(w);
                    total = total.plus(w.amount());
                }
            }
            Money reached = total;
            var over = taken.stream()
                    .filter(w -> law.maxWithdrawal(limitDay.apply(w)).isLessThan(reached))
                    .map(HbpWithdrawal::index)
                    .toList();
            if (over.isEmpty()) {
                return taken.stream().map(HbpWithdrawal::index).collect(Collectors.toSet());
            }
            dropped.addAll(over);
        }
    }

    /**
     * @param received       the year's eligible amounts
     * @param deemedLastYear the January ones deemed received at the end of the year before (s. 146.01(2)(d))
     * @param ownBeforeDeath one of the year's was received before a spouse's death (s. 146.01(7)(c)(i))
     * @param treatments     each HBP withdrawal's, by the withdrawals' index
     */
    @Builder
    private record HbpReceipts(
            Money received, Money deemedLastYear, boolean ownBeforeDeath, Map<Integer, Treatment> treatments) {

        HbpReceipts {
            treatments = Maps.copyOf(treatments);
        }
    }

    /**
     * The period's completion date (s. 146.01(1) "completion date" (c)): the open period's, a January amount deemed
     * received in the year before joining it; this year's own amounts' (October 1 of next year); for an amount deemed
     * received at a spouse's death, that of the person's own received before the death (s. 146.01(7)(c)(i)), else the
     * request's, the spouse's last ((7)(c)(ii)), which the person's own received after the death take too ((7)(d)).
     */
    private static LocalDate hbpCompletionDate(
            RrspRequest.@Nullable HomeBuyersPlan before,
            Period period,
            HbpReceipts receipts,
            Money fromSpouse,
            RrspRules.HomeBuyersPlan law,
            Year year) {
        boolean asGiven = period.open()
                || !receipts.received().isPositive()
                || (fromSpouse.isPositive() && !receipts.ownBeforeDeath());
        return asGiven ? requireNonNull(before).getCompletionDate() : law.completionDateFor(year);
    }

    /**
     * s. 146.01(4) with (4.1) and (4.2): A nil through the completion date's year (and the deferral's years after it)
     * and in a year of death or departure; B nil, and E every designation of the period, in the first repayment year;
     * D the repayment years before this one, at most 14.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(4.1)", name = "Temporary repayment relief: application")
    @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(4.2)", name = "Temporary repayment relief: conditions")
    private static Instalment hbpInstalment(
            RrspRequest request,
            RrspRules.HomeBuyersPlan law,
            LocalDate completionDate,
            Period period,
            Money precedingYears,
            Money designation) {
        Year year = request.getYear();
        Year completionYear = Year.from(completionDate);
        var deferral = law.getDeferred();
        boolean deferred = !completionYear.isBefore(deferral.getCompletionFrom())
                && !completionYear.isAfter(deferral.getCompletionTo());
        Year lastNil = completionYear.plusYears(deferred ? deferral.getYears() : 0); // A(a)(ii), (4.1)(a)(iii), (4.2)
        boolean firstRepayment = !year.minusYears(1).isAfter(lastNil); // B(a), E(a), (4.1)(b), (d)
        Money a = leavesIn(request) || !year.isAfter(lastNil) ? Money.ZERO : precedingYears;
        int d = Math.clamp(Years.between(lastNil.plusYears(1), year), 0, law.getRepaymentYears() - 1);
        var formula = Formula.of(
                a,
                firstRepayment ? Money.ZERO : period.b(),
                period.c(),
                law.getRepaymentYears() - d,
                firstRepayment ? period.b() : Money.ZERO,
                designation);
        return Instalment.builder().repaymentYears(d).formula(formula).build();
    }

    /**
     * s. 146.02: each withdrawal's treatment, the repayment period, the instalment and what the year's departure or
     * death includes.
     */
    private Plan<LifelongLearningPlanResult> lifelongLearningPlan(RrspRules.LifelongLearningPlan law) {
        Year year = request.getYear();
        var before = request.findLifelongLearningPlan();
        var period = before.map(p ->
                        Period.of(p.getEligibleAmountsReceived(), p.getRepaymentsDesignated(), p.getAmountsIncluded()))
                .orElse(Period.NONE);
        Year start = period.open() ? before.orElseThrow().getParticipationPeriodStart() : year;
        return new LlpPlan(law, period, start).evaluate(before.orElse(null));
    }

    @RequiredArgsConstructor
    private final class LlpPlan {

        private final RrspRules.LifelongLearningPlan law;
        private final Period period;
        private final Year start;

        private Plan<LifelongLearningPlanResult> evaluate(RrspRequest.@Nullable LifelongLearningPlan before) {
            Year year = request.getYear();
            Set<Year> students = before == null ? Set.of() : before.getQualifyingStudentYears();
            var repaymentStart =
                    period.open() ? repaymentPeriodStart(start, students, year, law) : Optional.<Year>empty();
            RrspRequest.@Nullable Payment atSpousesDeath = before == null
                    ? null
                    : before.findEligibleAmountAtSpousesDeath().orElse(null);
            var receipts = llpWithdrawals(
                    period.open() ? requireNonNull(before).getDesignatedPerson() : null,
                    repaymentStart.isPresent(),
                    atSpousesDeath);
            Money fromSpouse = atSpousesDeath == null ? Money.ZERO : atSpousesDeath.getAmount();
            if (!period.open() && !receipts.received().isPositive() && !fromSpouse.isPositive()) {
                return Plan.absent(receipts.treatments());
            }
            var result = llpResult(repaymentStart.orElse(null), receipts, fromSpouse);
            return Plan.<LifelongLearningPlanResult>builder()
                    .result(result)
                    .treatments(receipts.treatments())
                    .designated(result.designatedRepayment())
                    .included(result.shortfall().plus(result.departureIncome()).plus(result.deathIncome()))
                    .build();
        }

        private LifelongLearningPlanResult llpResult(
                @Nullable Year repaymentStart, LlpReceipts receipts, Money fromSpouse) {
            Money all = period.a().plus(receipts.received()).plus(fromSpouse);
            Money designation = designation(payments, RrspRequest.Contribution::getLifelongLearningPlanRepayment)
                    .min(balance(all, period.b(), period.c())); // s. 146.02(3)(b)
            var instalment = llpInstalment(request, law, repaymentStart, period, designation);
            boolean spouseElects = request.findLifelongLearningPlan()
                    .map(RrspRequest.LifelongLearningPlan::isSpouseElects)
                    .orElse(false);
            var leaving = leaving(
                    all,
                    period,
                    designation,
                    RrspRequest.Contribution::getLifelongLearningPlanRepayment,
                    law.getDepartureRepaymentDays(),
                    spouseElects);
            return LifelongLearningPlanResult.builder()
                    .eligibleAmounts(receipts.received())
                    .participationPeriodStart(start)
                    .designatedPerson(receipts.person())
                    .repaymentPeriodStart(repaymentStart)
                    .repaymentYears(instalment.repaymentYears())
                    .minimumRepayment(instalment.formula().minimum())
                    .designatedRepayment(designation)
                    .shortfall(instalment.formula().included())
                    .departureIncome(leaving.departureIncome())
                    .deathIncome(leaving.deathIncome())
                    .deemedReceivedBySpouse(leaving.deemedReceivedBySpouse())
                    .balanceAtYearEnd(
                            leaving.balanceAtYearEnd(instalment.formula().included()))
                    .build();
        }

        /**
         * The year's LLP withdrawals, each an eligible amount, an excluded withdrawal or income (s. 146.02(1); s.
         * 146(8)), and whether it is withheld on (Reg. 104.1(1)); the period's designated person.
         *
         * @param person the open period's designated person; empty: none yet
         */
        private LlpReceipts llpWithdrawals(
                @Nullable DesignatedPerson person, boolean repaying, RrspRequest.@Nullable Payment atSpousesDeath) {
            var year = LlpYear.builder()
                    .law(law)
                    .period(period)
                    .year(request.getYear())
                    .lastWithdrawalYear(start.plusYears(law.getLastWithdrawalYearOfPeriod() - 1L))
                    .repaying(repaying)
                    .atSpousesDeath(atSpousesDeath)
                    .death(request.findDateOfDeath().orElse(null))
                    .departure(request.findDepartureFromCanada().orElse(null))
                    .build();
            var run = LlpRun.builder()
                    .received(Money.ZERO)
                    .certified(Money.ZERO)
                    .person(person)
                    .build();
            var treatments = new HashMap<Integer, Treatment>();
            for (int i = 0; i < sorted.size(); i++) {
                if (sorted.get(i) instanceof LifelongLearningPlanWithdrawal w) {
                    var step = llpWithdrawal(year, w, run);
                    treatments.put(i, step.treatment());
                    run = step.next();
                }
            }
            // Only an amount deemed received at the spouse's death opening the period, the person is its designated
            // person (s. 146.02(7)(c)); (7)(d) keeps another only for an own amount before the death, which set it.
            var designatedPerson = run.person();
            return LlpReceipts.builder()
                    .received(run.received())
                    .person(designatedPerson == null ? DesignatedPerson.INDIVIDUAL : designatedPerson)
                    .treatments(treatments)
                    .build();
        }
    }

    /** What the LLP's withdrawals need of the year and the period. */
    @Builder
    private record LlpYear(
            RrspRules.LifelongLearningPlan law,
            Period period,
            Year year,
            Year lastWithdrawalYear,
            boolean repaying,
            RrspRequest.@Nullable Payment atSpousesDeath,
            @Nullable LocalDate death,
            @Nullable LocalDate departure) {}

    /** The withdrawals so far: the eligible amounts, the certified amounts and the designated person, if set. */
    @Builder
    private record LlpRun(
            Money received, Money certified, @Nullable DesignatedPerson person) {}

    @Builder
    private record LlpStep(Treatment treatment, LlpRun next) {}

    private static LlpStep llpWithdrawal(LlpYear year, LifelongLearningPlanWithdrawal w, LlpRun run) {
        LocalDate date = w.getDate();
        var person = designatedPersonAt(year, run.person(), date);
        Money certified = run.certified().plus(w.getAmount());
        boolean residentAt = residentAt(year, date);
        Money receivedByThen = run.received().plus(deemedBy(year.atSpousesDeath(), date));
        boolean conditions = llpConditions(year, w, person, receivedByThen);
        boolean eligible = conditions && residentToYearEnd(year) && staysEnrolled(year, w); // (g), (h)
        // "excluded withdrawal" (b): eligible but for (g) and (h), received while resident, repaid in time.
        boolean excluded = !eligible && conditions && residentAt && w.isRepaidAsExcludedWithdrawal();
        boolean withheldOn = llpWithheldOn(year, w, certified, residentAt);
        var treatment = Treatment.builder()
                .homeBuyersPlanAmount(Money.ZERO)
                .lifelongLearningPlanAmount(eligible ? w.getAmount() : Money.ZERO)
                .income(!eligible && !excluded)
                .withheldOn(withheldOn)
                .build();
        var next = LlpRun.builder()
                .received(eligible ? run.received().plus(w.getAmount()) : run.received())
                .certified(withheldOn ? run.certified() : certified)
                .person(eligible ? w.getDesignatedPerson() : person)
                .build();
        return LlpStep.builder().treatment(treatment).next(next).build();
    }

    /**
     * (e): an amount deemed received at the spouse's death before it is the person's own (s. 146.02(7)(c)) where no
     * earlier amount set another ((7)(d)); the request gives days, so one that day comes first.
     */
    private static @Nullable DesignatedPerson designatedPersonAt(
            LlpYear year, @Nullable DesignatedPerson person, LocalDate date) {
        var atSpousesDeath = year.atSpousesDeath();
        return person == null
                        && atSpousesDeath != null
                        && atSpousesDeath.getDate().isBefore(date)
                ? DesignatedPerson.INDIVIDUAL
                : person;
    }

    /**
     * "eligible amount" (b) to (f) and (i), but for the residence (g) and the studies (h): the person (b), (e) and the
     * limits (c), (d), {@code received} the year's eligible amounts by then with the one deemed at the spouse's death
     * (s. 146.02(7)(b)).
     */
    private static boolean llpConditions(
            LlpYear year, LifelongLearningPlanWithdrawal w, @Nullable DesignatedPerson person, Money received) {
        var law = year.law();
        Money soFar = received.plus(w.getAmount());
        return (person == null || person == w.getDesignatedPerson()) // (b), (e)
                && !soFar.isGreaterThan(law.getMaxPerYear())
                && !year.period().a().plus(soFar).isGreaterThan(law.getMaxTotal())
                && w.isEnrolledOrEntitledToEnrol() // (f)
                // (i): a year past the period's fifth is in its repayment period, begun by its sixth.
                && !(year.period().open()
                        && (year.repaying()
                                || (year.year().equals(year.lastWithdrawalYear())
                                        && w.getDate().getMonth() != Month.JANUARY)));
    }

    /**
     * (g): resident to the year's end, or to the death; the year's departure is never after the death, and on the day
     * of the death comes first.
     */
    private static boolean residentToYearEnd(LlpYear year) {
        return year.departure() == null;
    }

    /**
     * (h), "except where the individual dies after the particular time and before April of the following year": the
     * year's death, no withdrawal being after it (one on its day was received before it).
     */
    private static boolean staysEnrolled(LlpYear year, LifelongLearningPlanWithdrawal w) {
        return w.isStaysEnrolled() || year.death() != null;
    }

    private static boolean residentAt(LlpYear year, LocalDate date) {
        var departure = year.departure();
        return departure == null || date.isBefore(departure);
    }

    /** Reg. 104.1(1), what the RC96 certifies: (a) the student, (b) residence, (c) and (d) the limits. */
    private static boolean llpWithheldOn(
            LlpYear year, LifelongLearningPlanWithdrawal w, Money certified, boolean residentAt) {
        return !w.isEnrolledOrEntitledToEnrol()
                || !residentAt
                || certified.isGreaterThan(year.law().getMaxPerYear())
                || year.period().a().plus(certified).isGreaterThan(year.law().getMaxTotal());
    }

    /** @param treatments each LLP withdrawal's, by the withdrawals' index */
    @Builder
    private record LlpReceipts(Money received, DesignatedPerson person, Map<Integer, Treatment> treatments) {

        LlpReceipts {
            treatments = Maps.copyOf(treatments);
        }
    }

    /**
     * s. 146.02(4): A nil outside the repayment period and in a year of death or departure; B nil, and E every
     * designation of the period, in its first year; D its years before this one, at most 9.
     */
    private static Instalment llpInstalment(
            RrspRequest request,
            RrspRules.LifelongLearningPlan law,
            @Nullable Year repaymentStart,
            Period period,
            Money designation) {
        Year year = request.getYear();
        boolean firstRepayment = year.equals(repaymentStart);
        Money a = leavesIn(request) || repaymentStart == null ? Money.ZERO : period.a();
        int d = repaymentStart == null
                ? 0
                : Math.clamp(Years.between(repaymentStart, year), 0, law.getRepaymentYears() - 1);
        var formula = Formula.of(
                a,
                firstRepayment ? Money.ZERO : period.b(),
                period.c(),
                law.getRepaymentYears() - d,
                firstRepayment ? period.b() : Money.ZERO,
                designation);
        return Instalment.builder().repaymentYears(d).formula(formula).build();
    }

    /** The period at the year's start (s. 146.01(4)'s, 146.02(4)'s A, B and C); one whose balance is nil is over. */
    @Builder
    private record Period(boolean open, Money a, Money b, Money c) {

        static final Period NONE = Period.builder()
                .open(false)
                .a(Money.ZERO)
                .b(Money.ZERO)
                .c(Money.ZERO)
                .build();

        static Period of(Money a, Money b, Money c) {
            return balance(a, b, c).isPositive()
                    ? Period.builder().open(true).a(a).b(b).c(c).build()
                    : NONE;
        }
    }

    /** @param repaymentYears D */
    @Builder
    private record Instalment(int repaymentYears, Formula formula) {}

    private Leaving leaving(
            Money all,
            Period period,
            Money designation,
            Function<RrspRequest.Contribution, Money> part,
            int days,
            boolean spouseElects) {
        Money departureIncome = RepaymentPlans.departureIncome(
                request.findDepartureFromCanada().orElse(null),
                balance(all, period.b(), period.c()),
                designation,
                payments,
                part,
                days);
        Money atDeath = request.findDateOfDeath().isPresent()
                ? balance(all, period.b().plus(designation), period.c())
                : Money.ZERO;
        return Leaving.builder()
                .all(all)
                .period(period)
                .designation(designation)
                .departureIncome(departureIncome)
                .deathIncome(spouseElects ? Money.ZERO : atDeath)
                .deemedReceivedBySpouse(spouseElects ? atDeath : Money.ZERO)
                .build();
    }

    /**
     * What a departure (s. 146.01(5), 146.02(5)) and a death ((6), unless the spouse elects, (7)) include of the
     * balance in the year.
     */
    @Builder
    private record Leaving(
            Money all,
            Period period,
            Money designation,
            Money departureIncome,
            Money deathIncome,
            Money deemedReceivedBySpouse) {

        /** The balance at next year's start: the year's designation and inclusions off it. */
        Money balanceAtYearEnd(Money shortfall) {
            return balance(
                    all,
                    period.b().plus(designation),
                    period.c().plus(shortfall).plus(departureIncome).plus(deathIncome));
        }
    }

    private static Money designation(
            List<RrspRequest.Contribution> payments, Function<RrspRequest.Contribution, Money> part) {
        return Money.sum(payments.stream().map(part).toList());
    }

    /** A death or a departure from Canada: the request's are the year's. */
    private static boolean leavesIn(RrspRequest request) {
        return request.findDateOfDeath().isPresent()
                || request.findDepartureFromCanada().isPresent();
    }

    /**
     * The payments s. 146.01(3)(a) and s. 146.02(3)(a) let be designated, each with its parts designated: the year's
     * contributions, those of the 60 days after, and what of those of its first 60 days given on last year's return was
     * neither deducted nor designated for last year.
     */
    static List<RrspRequest.Contribution> designable(RrspRequest request) {
        return Stream.concat(
                        Stream.concat(
                                request.getContributions().stream(), request.getContributionsAfterYear().stream()),
                        request.getContributionsReportedLastYear().stream()
                                .map(r -> RrspRequest.Contribution.builder()
                                        .date(r.getDate())
                                        .amount(r.getAmount()
                                                .minus(r.getDeductedLastYear())
                                                .minus(r.getDesignatedLastYear())
                                                .minus(r.getExcludedWithdrawalRepayment())
                                                .atLeastZero())
                                        .homeBuyersPlanRepayment(r.getHomeBuyersPlanRepayment())
                                        .lifelongLearningPlanRepayment(r.getLifelongLearningPlanRepayment())
                                        .build()))
                .toList();
    }

    /**
     * s. 146.02(1) "repayment period" (a), where it has begun by the year: the third to fifth calendar year of the
     * participation period where the designated person is a qualifying student in neither it nor the year before, the
     * first such, the sixth otherwise.
     */
    static Optional<Year> repaymentPeriodStart(
            Year participationStart, Set<Year> qualifyingStudentYears, Year year, RrspRules.LifelongLearningPlan law) {
        for (int k = law.getEarliestRepaymentYearOfPeriod(); k <= law.getLatestStudentTestedYearOfPeriod(); k++) {
            Year candidate = participationStart.plusYears(k - 1L);
            if (candidate.isAfter(year)) {
                return Optional.empty();
            }
            if (!qualifyingStudentYears.contains(candidate)
                    && !qualifyingStudentYears.contains(candidate.minusYears(1))) {
                return Optional.of(candidate);
            }
        }
        Year last = participationStart.plusYears(law.getLatestRepaymentYearOfPeriod() - 1L);
        return last.isAfter(year) ? Optional.empty() : Optional.of(last);
    }

    /**
     * s. 146.01(4), 146.02(4): [(A − B − C) / (n − D)] − E, included where it is above nil; the minimum repayment is
     * what E would have to be for none (its designation for the year nil, the earlier ones counted where E counts
     * them).
     */
    @Builder
    record Formula(Money minimum, Money included) {

        /**
         * The year's, {@code earlierInE} the earlier designations E counts: all of them in the first repayment year
         * (E(a)), none otherwise.
         */
        static Formula of(Money a, Money b, Money c, int years, Money earlierInE, Money designation) {
            // At the cent, half up, as the statement's minimum repayment and line 12900 write it.
            Money instalment = a.minus(b).minus(c).dividedBy(years).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money minimum = instalment.minus(earlierInE).atLeastZero();
            return Formula.builder()
                    .minimum(minimum)
                    .included(instalment.minus(earlierInE).minus(designation).atLeastZero())
                    .build();
        }
    }

    /**
     * The LLP's eligible amount deemed received at the spouse's death (s. 146.02(7)(b)), where it is before the day: one
     * of the year's eligible amounts received "at or before" it, for "eligible amount" (c), (d). The request gives days,
     * so a withdrawal on the day of the death comes before it, as for (e).
     */
    private static Money deemedBy(RrspRequest.@Nullable Payment atSpousesDeath, LocalDate day) {
        return atSpousesDeath == null || !atSpousesDeath.getDate().isBefore(day)
                ? Money.ZERO
                : atSpousesDeath.getAmount();
    }

    /**
     * s. 146.01(5), 146.02(5): ceasing to be resident in the year, the eligible amounts less the earlier years'
     * designations and inclusions (the balance before the year's) and less the designations "in respect of amounts paid
     * not later than 60 days after that time" (the filing-date condition not modelled), never below nil.
     */
    private static Money departureIncome(
            @Nullable LocalDate departure,
            Money balanceBefore,
            Money designation,
            List<RrspRequest.Contribution> payments,
            Function<RrspRequest.Contribution, Money> part,
            int days) {
        if (departure == null) {
            return Money.ZERO;
        }
        LocalDate last = departure.plusDays(days);
        Money designatedInTime = Money.sum(payments.stream()
                        .filter(p -> !p.getDate().isAfter(last))
                        .map(part)
                        .toList())
                .min(designation);
        return balanceBefore.minus(designatedInTime).atLeastZero();
    }

    /** s. 146.01(1) "HBP balance", 146.02(1) "LLP balance": never below nil. */
    private static Money balance(Money received, Money designated, Money included) {
        return received.minus(designated).minus(included).atLeastZero();
    }
}
