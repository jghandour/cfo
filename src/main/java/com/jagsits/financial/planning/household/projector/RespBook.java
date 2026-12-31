package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.registered.RespCalculator;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.EducationalProgram;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest.Withdrawal;
import com.jagsits.financial.personal.registered.RespCalculator.RespResponse;
import com.jagsits.financial.personal.registered.RespRules;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.RespAccount;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Taxpayer;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Each RESP account's pools (contributions, the assisted ones among them, CESG, CLB and accumulated income), each
 * beneficiary's lifetime figures, and each subscriber's AIP reductions used; the law is the {@link RespCalculator}'s:
 * the year's grants on December 31, each withdrawal's EAP limit, apportionment and grant repayment as it's paid, and
 * the plan's end (the AIP rolled to the subscriber's RRSP within its room and the lifetime reduction, the rest taxed
 * with Part X.5's tax).
 */
final class RespBook {

    private final RespCalculator calculator;
    private final RespRules rules;
    private final InflationIndexRequest prices;
    private final LifeEvents events;
    private final PersonalTaxRules taxRules;
    private final InflationIndex indexation;
    private final List<Dependant> allDependants;
    private final Map<AccountId, RespPlanState> plans = new LinkedHashMap<>();
    private final Map<PersonId, BeneficiaryState> beneficiaries = new LinkedHashMap<>();
    /** By subscriber: T1172 line 5, the AIPs RRSP deductions reduced so far. */
    private final Map<PersonId, Money> aipReductionsUsed = new HashMap<>();

    private final Map<Year, Map<PersonId, Money>> eapIncomeByYear = new HashMap<>();
    private final Map<Year, Map<PersonId, Money>> aipIncomeByYear = new HashMap<>();
    private final Map<Year, Map<PersonId, Money>> aipAdditionalTaxByYear = new HashMap<>();
    private final Map<Year, Map<PersonId, List<AipTermination>>> aipTerminationsByYear = new HashMap<>();

    @Builder
    private record AipTermination(
            RespPlanState plan,
            BeneficiaryState ben,
            Function<RespPlanState, PersonId> owner,
            LocalDate date,
            Money aipAmount,
            Money rolledToRrsp,
            Money priorReductionsUsed) {}

    RespBook(
            RespCalculator calculator,
            RespRules rules,
            InflationIndexRequest prices,
            LifeEvents events,
            PersonalTaxRules taxRules,
            InflationIndex indexation,
            List<Account> accounts,
            List<Dependant> dependants,
            List<Taxpayer> people,
            Year startYear) {
        this.calculator = calculator;
        this.rules = rules;
        this.prices = prices;
        this.events = events;
        this.taxRules = taxRules;
        this.indexation = indexation;
        this.allDependants = List.copyOf(dependants);
        people.forEach(p -> aipReductionsUsed.put(p.getId(), p.getOpening().getAipRrspReductionsUsed()));
        var dependantsById = new HashMap<PersonId, Dependant>();
        dependants.forEach(d -> dependantsById.put(d.getId(), d));
        var plansOf = new LinkedHashMap<Dependant, List<RespAccount>>();
        for (var account : accounts) {
            if (!(account instanceof RespAccount resp)) {
                continue;
            }
            Money contributions = resp.openingValue()
                    .minus(resp.getGrantBalance())
                    .minus(resp.getClbBalance())
                    .minus(resp.getAccumulatedIncomeBalance())
                    .atLeastZero();
            var plan = new RespPlanState(resp, resp.findOpenedYear().orElse(startYear));
            plan.originalSubscribers.add(resp.getOwnerId());
            resp.findCoOwnerId().ifPresent(plan.originalSubscribers::add);
            plan.contributionsPool = contributions;
            plan.assistedPool = resp.findAssistedContributionsBalance()
                    .orElse(contributions)
                    .min(contributions);
            plan.grantPool = resp.getGrantBalance();
            plan.clbPool = resp.getClbBalance();
            plan.accumulatedIncomePool = resp.getAccumulatedIncomeBalance();
            plans.put(resp.getId(), plan);
            for (var benId : resp.getBeneficiaryIds()) {
                var dep = dependantsById.get(benId);
                if (dep != null) {
                    plansOf.computeIfAbsent(dep, _ -> new ArrayList<>()).add(resp);
                }
            }
        }
        plansOf.forEach((dep, theirs) -> beneficiaries.put(
                dep.getId(), opening(dep, theirs, rules.age16And17Ages().getFirst())));
    }

    /**
     * A beneficiary's opening figures, each the beneficiary's across their plans: as the plan that states it gives it
     * (the plans that state one agree, {@code RespOpeningFacts}); the years assisted contributions were withdrawn, each
     * plan's.
     */
    private static BeneficiaryState opening(Dependant dep, List<RespAccount> theirs, int ageOf16) {
        var id = dep.getId();
        var ben = new BeneficiaryState(dep, Year.from(dep.getBirthDate()).plusYears(ageOf16));
        ben.lifetimeContributions = stated(theirs, id, RespAccount::getLifetimeContributionsByBeneficiary)
                .orElse(Money.ZERO);
        ben.contributionsBeforeYearOf16 = stated(
                        theirs, id, RespAccount::getContributionsBeforeYearOf16NotWithdrawnByBeneficiary)
                .orElse(ben.lifetimeContributions);
        ben.contributionsFromYearOf16 =
                ben.lifetimeContributions.minus(ben.contributionsBeforeYearOf16).atLeastZero();
        ben.yearsWithMin100BeforeAge16 = stated(theirs, id, RespAccount::getYearsWithMin100BeforeAge16ByBeneficiary)
                .orElse(0);
        ben.unusedCesgRoom =
                stated(theirs, id, RespAccount::getUnusedCesgRoomByBeneficiary).orElse(Money.ZERO);
        ben.lifetimeCesg =
                stated(theirs, id, RespAccount::getLifetimeCesgByBeneficiary).orElse(Money.ZERO);
        ben.lifetimeClb =
                stated(theirs, id, RespAccount::getLifetimeClbByBeneficiary).orElse(Money.ZERO);
        ben.eapCesgReceived =
                stated(theirs, id, RespAccount::getEapCesgByBeneficiary).orElse(Money.ZERO);
        stated(theirs, id, RespAccount::getRecentEapsByBeneficiary)
                .orElse(List.of())
                .forEach(e -> ben.eaps.add(RespRequest.OtherEap.builder()
                        .date(e.getDate())
                        .amount(e.getAmount())
                        .build()));
        theirs.forEach(resp -> resp.findAssistedContributionsWithdrawnYear().ifPresent(ben.assistedWithdrawn::add));
        theirs.forEach(resp -> Optional.ofNullable(
                        resp.getExcessContributionsByBeneficiary().get(id))
                .ifPresent(excess -> ben.excessBySubscriber.putIfAbsent(resp.getOwnerId(), excess)));
        return ben;
    }

    private static <T> Optional<T> stated(
            List<RespAccount> theirs, PersonId id, Function<RespAccount, Map<PersonId, T>> figures) {
        return theirs.stream()
                .map(resp -> figures.apply(resp).get(id))
                .filter(Objects::nonNull)
                .findFirst();
    }

    boolean isEmpty() {
        return plans.isEmpty();
    }

    boolean isResp(AccountId accountId) {
        return plans.containsKey(accountId);
    }

    /**
     * Whether a contribution can be made to {@code accountId} on {@code date}: false when terminated, or when a family
     * plan has no living beneficiary under age 31 on {@code date} (ITA s. 146.1(2)(j)(ii)).
     */
    boolean canContribute(AccountId accountId, LocalDate date) {
        var plan = plans.get(accountId);
        if (plan == null) {
            return true;
        }
        if (plan.terminated) {
            return false;
        }
        if (!plan.account.isFamily()) {
            return true;
        }
        Year year = Year.from(date);
        return beneficiariesOf(plan, year).stream().anyMatch(ben -> eligibleForContribution(plan, ben, date));
    }

    /**
     * Maximum cash legally drawable from {@code accountId} on {@code date}: EAP room + contributions pool when a
     * beneficiary is enrolled in school in {@code year}, otherwise contributions pool only (grants and accumulated
     * income cannot leave as a non-educational refund).
     */
    Money drawable(AccountId accountId, Year year, LocalDate date, YearBooks books) {
        var plan = plans.get(accountId);
        if (plan == null || plan.terminated) {
            return Money.ZERO;
        }
        var ledger = books.ledger(accountId);
        Money balance = ledger.balance().atLeastZero();
        if (!balance.isPositive()) {
            return Money.ZERO;
        }
        Money accIncome = balance.minus(plan.contributionsPool)
                .minus(plan.grantPool)
                .minus(plan.clbPool)
                .atLeastZero();
        var enrolled = enrolledBeneficiaries(plan, year);
        if (enrolled.isEmpty()) {
            return plan.contributionsPool.min(balance);
        }
        Money eapPool = plan.grantPool.plus(plan.clbPool).plus(accIncome);
        var owner = owner(books);
        Money eapRoomTotal = Money.ZERO;
        for (var ben : enrolled) {
            var program = attendanceAt(ben.dependant, year, date) == Dependant.SchoolAttendance.Attendance.FULL_TIME
                    ? EducationalProgram.QUALIFYING
                    : EducationalProgram.SPECIFIED;
            boolean thirteenWeeks =
                    program == EducationalProgram.QUALIFYING && thirteenWeeksFullTime(ben.dependant, date);
            var req = request(plan, ben, year, owner)
                    .grantAccountBalance(plan.grantPool)
                    .clbAccountBalance(plan.clbPool)
                    .accumulatedIncomeBalance(accIncome)
                    .assistedContributionsBalance(plan.assistedPool)
                    .beneficiaryEligibleForEap(true)
                    .build();
            eapRoomTotal = eapRoomTotal.plus(calculator.eapRoom(req, date, program, thirteenWeeks));
        }
        return eapPool.min(eapRoomTotal).plus(plan.contributionsPool).min(balance);
    }

    /** Live RESP accounts where {@code studentId} is a beneficiary and enrolled in school in {@code year}. */
    List<AccountId> findRespsForStudent(PersonId studentId, Year year) {
        var ben = beneficiaries.get(studentId);
        if (ben == null || ben.dependant.attendanceIn(year).isEmpty() || !ben.dependant.isAliveIn(year)) {
            return List.of();
        }
        var result = new ArrayList<AccountId>();
        for (var plan : plans.values()) {
            if (!plan.terminated && plan.account.getBeneficiaryIds().contains(studentId)) {
                result.add(plan.account.getId());
            }
        }
        return result;
    }

    /**
     * What more the account's contributions in {@code year} would earn basic CESG on, its beneficiaries' together: the
     * December 31 requests as {@link #yearEnd} builds them for the beneficiaries' shares so far, through this plan's
     * (CESA s. 5(2), (3); CESR s. 4), the grants of the plans before this one taking the room first. When
     * {@code catchUp} is false, each beneficiary's contribution for the year is held to the current year's regular
     * annual basic CESG ceiling (excluding carry-forward room). The basic grant's room turns on no income, so the
     * requests carry none.
     */
    Money cesgMaximumRemaining(AccountId accountId, Year year, YearBooks books, boolean catchUp) {
        var plan = plans.get(accountId);
        if (plan == null || plan.terminated) {
            return Money.ZERO;
        }
        var bens = beneficiariesOf(plan, year);
        var owner = owner(books);
        var shares = shares(year, owner).stream()
                .filter(share -> bens.contains(share.ben()))
                .toList();
        int through = 0;
        for (int i = 0; i < shares.size(); i++) {
            if (shares.get(i).plan() == plan) {
                through = i + 1;
            }
        }
        var responses = grantResponses(
                shares.subList(0, through),
                shares,
                owner,
                share -> yearRequest(share.plan(), share.ben(), year, owner));
        Money annualBasicCap = rules.annualBasicCesgRoom()
                .dividedBy(rules.basicCesgRate())
                .toMoney(Precision.CENTS, RoundingMode.DOWN);
        Money remaining = Money.ZERO;
        for (int i = 0; i < through; i++) {
            if (shares.get(i).plan() == plan) {
                Money full = responses.get(i).grants().contributionForFullBasicCesg();
                if (!catchUp) {
                    var ben = shares.get(i).ben();
                    Money contributedThisYear = shares.stream()
                            .filter(s -> s.ben() == ben)
                            .map(Share::amount)
                            .reduce(Money.ZERO, Money::plus);
                    full = full.min(annualBasicCap.minus(contributedThisYear).atLeastZero());
                }
                remaining = remaining.plus(full);
            }
        }
        return remaining;
    }

    /** The plan's subscriber: its ledger's owner, the survivor after a rollover at death. */
    private static Function<RespPlanState, PersonId> owner(YearBooks books) {
        return plan -> books.ledger(plan.account.getId()).ownerId();
    }

    /** Records a contribution into an RESP on its day. */
    void recordContribution(AccountId accountId, Year year, Money amount, LocalDate date) {
        var plan = plans.get(accountId);
        if (plan == null || !amount.isPositive()) {
            return;
        }
        plan.contributionsPool = plan.contributionsPool.plus(amount);
        plan.yearContributions.merge(year, amount, Money::plus);
        plan.contributionDays
                .computeIfAbsent(year, _ -> new ArrayList<>())
                .add(RespRequest.Contribution.builder()
                        .date(date)
                        .amount(amount)
                        .build());
    }

    /**
     * Records a withdrawal out of an RESP. To a beneficiary at school in the year, an EAP first (taxed on the student's
     * return), within what the plan's grant and income pools hold and the payment's own limit (s. 146.1(2)(g.1)(ii)),
     * apportioned by the calculator (CESR s. 10); the rest a refund of contributions. With none at school, a refund of
     * contributions, the grant repaid on the assisted ones withdrawn (CESR s. 11(1)). Targets
     * {@code preferredBeneficiary} when given and enrolled in school in {@code year}, else the enrolled beneficiary
     * with the lowest EAPs drawn so far in {@code year}.
     */
    @Builder(toBuilder = true)
    record WithdrawalInput(
            Money balanceBeforeWithdrawal,
            Year year,
            Money amount,
            LocalDate date,
            @Nullable PersonId preferredBeneficiary) {
        WithdrawalInput {
            Objects.requireNonNull(balanceBeforeWithdrawal);
            Objects.requireNonNull(year);
            Objects.requireNonNull(amount);
            Objects.requireNonNull(date);
        }
    }

    void recordWithdrawal(HouseholdLedger ledger, YearEndTax yearEndTax, YearBooks books, WithdrawalInput withdrawal) {
        var plan = plans.get(ledger.account().getId());
        Money amount = withdrawal.amount();
        if (plan == null || !amount.isPositive()) {
            return;
        }
        // The investment growth inside the RESP since the last count is accumulated income.
        plan.accumulatedIncomePool = withdrawal
                .balanceBeforeWithdrawal()
                .minus(plan.contributionsPool)
                .minus(plan.grantPool)
                .minus(plan.clbPool)
                .atLeastZero();

        var enrolled = pickEnrolled(plan, withdrawal.year(), withdrawal.preferredBeneficiary());
        if (enrolled.isPresent()) {
            educational(plan, enrolled.get(), amount, withdrawal.date(), yearEndTax, owner(books));
        } else {
            refund(plan, withdrawal.year(), amount, withdrawal.date(), ledger, books);
        }
    }

    private Optional<BeneficiaryState> pickEnrolled(
            RespPlanState plan, Year year, @Nullable PersonId preferredBeneficiary) {
        var enrolled = enrolledBeneficiaries(plan, year);
        if (enrolled.isEmpty()) {
            return Optional.empty();
        }
        if (preferredBeneficiary != null) {
            var matched = enrolled.stream()
                    .filter(b -> preferredBeneficiary.equals(b.dependant.getId()))
                    .findFirst();
            if (matched.isPresent()) {
                return matched;
            }
        }
        return enrolled.stream().min(Comparator.comparing(b -> b.eapDrawnInYear));
    }

    private List<BeneficiaryState> enrolledBeneficiaries(RespPlanState plan, Year year) {
        return plan.account.getBeneficiaryIds().stream()
                .map(beneficiaries::get)
                .filter(b -> b != null
                        && b.dependant.isAliveIn(year)
                        && b.dependant.attendanceIn(year).isPresent())
                .toList();
    }

    private void educational(
            RespPlanState plan,
            BeneficiaryState ben,
            Money amount,
            LocalDate date,
            YearEndTax yearEndTax,
            Function<RespPlanState, PersonId> owner) {
        Year year = Year.from(date);
        var program = attendanceAt(ben.dependant, year, date) == Dependant.SchoolAttendance.Attendance.FULL_TIME
                ? EducationalProgram.QUALIFYING
                : EducationalProgram.SPECIFIED;
        boolean thirteenWeeks = program == EducationalProgram.QUALIFYING && thirteenWeeksFullTime(ben.dependant, date);
        Money eapPool = plan.grantPool.plus(plan.clbPool).plus(plan.accumulatedIncomePool);
        var request = withPools(request(plan, ben, year, owner), plan).beneficiaryEligibleForEap(true);
        Money room = calculator.eapRoom(request.build(), date, program, thirteenWeeks);
        Money eap = amount.min(eapPool).min(room);
        Money pse = amount.minus(eap).min(plan.contributionsPool).atLeastZero();
        var withdrawals = new ArrayList<Withdrawal>();
        if (eap.isPositive()) {
            withdrawals.add(Withdrawal.builder()
                    .date(date)
                    .amount(eap)
                    .type(Withdrawal.Type.EAP)
                    .program(program)
                    .enrolledThirteenConsecutiveWeeks(thirteenWeeks)
                    .build());
        }
        if (pse.isPositive()) {
            withdrawals.add(Withdrawal.builder()
                    .date(date)
                    .amount(pse)
                    .type(Withdrawal.Type.PSE)
                    .build());
        }
        if (!withdrawals.isEmpty()) {
            request.withdrawals(withdrawals);
        }
        var paid = calculator.calculate(request.build()).eapApportionment();
        plan.grantPool = plan.grantPool.minus(paid.cesgPortion()).atLeastZero();
        plan.clbPool = plan.clbPool.minus(paid.clbPortion()).atLeastZero();
        plan.accumulatedIncomePool =
                plan.accumulatedIncomePool.minus(paid.incomePortion()).atLeastZero();
        if (eap.isPositive()) {
            ben.eapCesgReceived = ben.eapCesgReceived.plus(paid.cesgPortion());
            ben.eapDrawnInYear = ben.eapDrawnInYear.plus(eap);
            ben.eaps.add(RespRequest.OtherEap.builder().date(date).amount(eap).build());
            eapIncomeByYear.computeIfAbsent(year, _ -> new HashMap<>()).merge(ben.dependant.getId(), eap, Money::plus);
            yearEndTax.addDependantOtherIncome(year, ben.dependant.getId(), eap);
        }
        withdrawContributions(plan, pse);
    }

    private void refund(
            RespPlanState plan, Year year, Money amount, LocalDate date, HouseholdLedger ledger, YearBooks books) {
        Money refunded = amount.min(plan.contributionsPool);
        if (!refunded.isPositive()) {
            return;
        }
        var owner = owner(books);
        plan.poolsBeforeRefunds.putIfAbsent(
                year,
                Pools.builder()
                        .grant(plan.grantPool)
                        .assisted(plan.assistedPool)
                        .build());
        var before = Objects.requireNonNull(plan.poolsBeforeRefunds.get(year));
        var bens = beneficiariesOf(plan, year);
        List<Money> shares = splitEqually(refunded, bens.size());
        Map<BeneficiaryState, Money> yearShares = yearShares(plan, year, owner);
        Money walkRepaidBefore = plan.yearGrantRepaidWalk.getOrDefault(year, Money.ZERO);
        Money walkRepaidAfter = Money.ZERO;
        for (int i = 0; i < bens.size(); i++) {
            var ben = bens.get(i);
            Money share = shares.get(i);
            Money netExcess = netExcessAt(plan, ben, year, date, owner);
            Money excessPart = share.min(netExcess);
            Money normalPart = share.minus(excessPart);

            Money benGrantBefore = splitEqually(before.grant(), bens.size()).get(i);
            Money benAssistedBefore =
                    splitEqually(before.assisted(), bens.size()).get(i);
            Money benRepaidBefore = repaymentSoFar(plan, ben, date, owner, benGrantBefore, benAssistedBefore);

            var benRefundList = plan.yearRefunds
                    .computeIfAbsent(year, _ -> new HashMap<>())
                    .computeIfAbsent(ben.dependant.getId(), _ -> new ArrayList<>());
            Money contributedSoFar = contributed(ben, year, owner);
            if (excessPart.isPositive()) {
                Money ownLeft = yearShares
                        .getOrDefault(ben, Money.ZERO)
                        .minus(plan.ownReturned(ben, year))
                        .atLeastZero();
                benRefundList.add(ben.returns(
                        year,
                        date,
                        excessPart,
                        excessPart.min(ownLeft),
                        contributedSoFar,
                        Withdrawal.Type.EXCESS_WITHDRAWAL));
            }
            if (normalPart.isPositive()) {
                Money ownLeft = yearShares
                        .getOrDefault(ben, Money.ZERO)
                        .minus(plan.ownReturned(ben, year))
                        .atLeastZero();
                Money assistedShare =
                        splitEqually(plan.assistedPool, bens.size()).get(i);
                Money unassisted = normalPart.minus(assistedShare).atLeastZero();
                benRefundList.add(ben.returns(
                        year,
                        date,
                        normalPart,
                        unassisted.min(ownLeft),
                        contributedSoFar,
                        Withdrawal.Type.NON_EDUCATIONAL_REFUND));
            }
            Money benRepaidAfter = repaymentSoFar(plan, ben, date, owner, benGrantBefore, benAssistedBefore);
            walkRepaidAfter = walkRepaidAfter.plus(benRepaidAfter);
            if (benRepaidAfter.isGreaterThan(benRepaidBefore)) {
                ben.assistedWithdrawn.add(year);
                ben.assistedWithdrawals.add(AssistedWithdrawal.builder()
                        .accountId(plan.account.getId())
                        .date(date)
                        .build());
            }
        }
        Money additionalRepayment = walkRepaidAfter.minus(walkRepaidBefore).atLeastZero();
        plan.yearGrantRepaidWalk.put(year, walkRepaidAfter);
        plan.yearTotalRefunded.merge(year, refunded, Money::plus);
        withdrawContributions(plan, refunded);
        Money cashRepayment = additionalRepayment.min(plan.grantPool).min(ledger.balance());
        if (cashRepayment.isPositive()) {
            plan.grantPool = plan.grantPool.minus(cashRepayment).atLeastZero();
            plan.yearGrantRepaidCash.merge(year, cashRepayment, Money::plus);
            books.withdraw(ledger, cashRepayment, date, HouseholdFlow.Reason.PAID_OUT, FlowOrigin.MANDATORY);
        }
    }

    /** Subscriber's net excess for {@code ben} on {@code date} immediately before a new refund (ITA s. 204.91(1)). */
    private Money netExcessAt(
            RespPlanState plan,
            BeneficiaryState ben,
            Year year,
            LocalDate date,
            Function<RespPlanState, PersonId> owner) {
        var builder = request(plan, ben, year, owner)
                .contributions(contributionDaysUpTo(plan, ben, year, date, owner))
                .otherContributions(otherPlansOnTheirDaysUpTo(plan, ben, year, date, owner))
                .otherRefundsOfPayments(otherRefundsUpTo(plan, ben, year, date, owner))
                .withdrawals(withdrawalsOf(plan, ben, year));
        return calculator.calculate(builder.build()).overContributionTax().yearEndExcess();
    }

    /** Cumulative grant repayment walked for {@code ben} in {@code plan} up to {@code date} (CESR s. 11(1), (2)). */
    private Money repaymentSoFar(
            RespPlanState plan,
            BeneficiaryState ben,
            LocalDate date,
            Function<RespPlanState, PersonId> owner,
            Money grantBefore,
            Money assistedBefore) {
        Year year = Year.from(date);
        var builder = request(plan, ben, year, owner)
                .grantAccountBalance(grantBefore)
                .assistedContributionsBalance(assistedBefore)
                .beneficiaryEligibleForEap(false)
                .contributions(contributionDaysUpTo(plan, ben, year, date, owner))
                .otherContributions(otherPlansOnTheirDaysUpTo(plan, ben, year, date, owner))
                .otherRefundsOfPayments(otherRefundsUpTo(plan, ben, year, date, owner))
                .withdrawals(withdrawalsOf(plan, ben, year));
        return calculator.calculate(builder.build()).eapApportionment().grantRepayment();
    }

    private static List<Withdrawal> withdrawalsOf(RespPlanState plan, BeneficiaryState ben, Year year) {
        return plan.refunds(ben, year).stream()
                .map(refund -> Withdrawal.builder()
                        .date(refund.date())
                        .amount(refund.amount())
                        .type(refund.type())
                        .contributionsOfTheYear(refund.ofTheYear())
                        .contributionsBeforeYearOf16(refund.beforeYearOf16())
                        .build())
                .toList();
    }

    /** The beneficiary's contributions of the year so far, their shares in all their live plans. */
    private Money contributed(BeneficiaryState ben, Year year, Function<RespPlanState, PersonId> owner) {
        return plans.values().stream()
                .filter(plan -> !plan.terminated)
                .map(plan -> yearShares(plan, year, owner).getOrDefault(ben, Money.ZERO))
                .collect(Money.summing());
    }

    /** Contributions withdrawn, the assisted ones first (CESR s. 2(a)). */
    private static void withdrawContributions(RespPlanState plan, Money withdrawn) {
        if (!withdrawn.isPositive()) {
            return;
        }
        plan.contributionsPool = plan.contributionsPool.minus(withdrawn).atLeastZero();
        plan.assistedPool = plan.assistedPool.minus(withdrawn).atLeastZero();
    }

    /**
     * December 31: each beneficiary's grants and CLB for the year's contributions (shared equally among those the
     * grants are still paid for, or all of them when none is), each plan's request with the beneficiary's other plans'
     * contributions of the year ({@link #grantResponses}), the excess contributions' tax, and the plan's end in the
     * year the calculator gives (s. 146.1(2)(i)).
     */
    void yearEnd(
            YearStep.YearContext context,
            YearBooks books,
            LocalDate date,
            Money januaryIncome,
            Money benefitYearIncome) {
        if (plans.isEmpty()) {
            return;
        }
        Year year = context.year();
        var timeline = context.timeline();
        var events = context.events();
        var owner = owner(books);
        applyAutomaticEapDrawdown(year, date, books, owner);
        var shares = shares(year, owner);
        BiFunction<RespPlanState, BeneficiaryState, RespRequest.RespRequestBuilder> yearBuilder =
                (plan, ben) -> yearRequest(plan, ben, year, owner)
                        .province(timeline.getPerson(owner.apply(plan)).provinceIn(year))
                        .adjustedFamilyIncome(januaryIncome)
                        .benefitYearAdjustedFamilyIncome(benefitYearIncome);
        var responses = grantResponses(shares, shares, owner, share -> yearBuilder.apply(share.plan(), share.ben()));
        var yearEndExcess = excessTax(context, owner, yearBuilder, books, date);
        closeGrantYear(shares, responses);
        for (var plan : plans.values()) {
            if (plan.terminated) {
                continue;
            }
            var ledger = books.ledger(plan.account.getId());
            var ownerId = ledger.ownerId();
            Money totalCesg = Money.ZERO;
            Money totalClb = Money.ZERO;
            Money totalWalkRepaid = Money.ZERO;
            Money totalAssistedInYear = Money.ZERO;
            for (int i = 0; i < shares.size(); i++) {
                if (shares.get(i).plan() != plan) {
                    continue;
                }
                RespResponse resp = responses.get(i);
                totalCesg = totalCesg.plus(resp.grants().totalCesg());
                totalClb = totalClb.plus(resp.grants().clb());
                totalWalkRepaid = totalWalkRepaid.plus(resp.eapApportionment().grantRepayment());
                totalAssistedInYear = totalAssistedInYear.plus(resp.grants().assistedContributions());
            }
            Money cashAlreadyRepaid = plan.yearGrantRepaidCash.getOrDefault(year, Money.ZERO);
            Money unpaidRepayment = totalWalkRepaid.minus(cashAlreadyRepaid).atLeastZero();
            Money netCesg = totalCesg.minus(unpaidRepayment);
            if (netCesg.isPositive()) {
                plan.grantPool = plan.grantPool.plus(netCesg);
            } else if (netCesg.isNegative()) {
                Money extraRepay = netCesg.negate().min(plan.grantPool).min(ledger.balance());
                if (extraRepay.isPositive()) {
                    plan.grantPool = plan.grantPool.minus(extraRepay).atLeastZero();
                    books.withdraw(ledger, extraRepay, date, HouseholdFlow.Reason.PAID_OUT, FlowOrigin.MANDATORY);
                }
            }
            plan.clbPool = plan.clbPool.plus(totalClb);
            Money depositTotal = netCesg.atLeastZero().plus(totalClb);
            if (depositTotal.isPositive()) {
                books.deposit(ledger, depositTotal, date, HouseholdFlow.Reason.PAYMENT, FlowOrigin.MANDATORY, Map.of());
            }
            var beforeRefunds = plan.poolsBeforeRefunds.get(year);
            if (beforeRefunds == null) {
                plan.assistedPool = plan.assistedPool.plus(totalAssistedInYear);
            } else {
                // Reconstruct ending assisted pool accounting for assisted contributions added and withdrawn in year.
                Money refundedInYear = plan.yearTotalRefunded.getOrDefault(year, Money.ZERO);
                plan.assistedPool = beforeRefunds
                        .assisted()
                        .plus(totalAssistedInYear)
                        .minus(refundedInYear)
                        .atLeastZero()
                        .min(plan.contributionsPool);
            }

            // The growth and the grants since: the accumulated income.
            plan.accumulatedIncomePool = ledger.balance()
                    .minus(plan.contributionsPool)
                    .minus(plan.grantPool)
                    .minus(plan.clbPool)
                    .atLeastZero();

            var any = plan.account.getBeneficiaryIds().stream()
                    .map(beneficiaries::get)
                    .filter(b -> b != null)
                    .findFirst();
            Optional<Year> ends = any.flatMap(ben -> Optional.ofNullable(calculator
                    .calculate(request(plan, ben, year, owner).build())
                    .planLimits()
                    .terminationYear()));
            if (ends.isPresent()
                    && !year.isBefore(ends.get())
                    && events.isAlive(ownerId, year)
                    && ledger.balance().isPositive()) {
                Money returned = terminatePlan(plan, any.orElseThrow(), ledger, books, date);
                // The contributions returned withdraw the subscriber's excess for each beneficiary, their equal share
                // (s. 204.91(1)(b)), as the plan's refunds do.
                var bens = beneficiariesOf(plan, year);
                List<Money> returnedShares = splitEqually(returned, bens.size());
                for (int i = 0; i < bens.size(); i++) {
                    var bySubscriber = yearEndExcess.get(bens.get(i));
                    Money withdrawn = returnedShares.get(i);
                    if (bySubscriber != null) {
                        bySubscriber.computeIfPresent(
                                ownerId, (_, left) -> left.minus(withdrawn).atLeastZero());
                        for (var original : plan.originalSubscribers) {
                            if (!original.equals(ownerId)) {
                                bySubscriber.computeIfPresent(
                                        original,
                                        (_, left) -> left.minus(withdrawn).atLeastZero());
                            }
                        }
                    }
                }
            }
        }
        yearEndExcess.forEach((ben, bySubscriber) -> {
            ben.excessBySubscriber.clear();
            ben.excessBySubscriber.putAll(bySubscriber);
        });
        beneficiaries.values().forEach(ben -> ben.closeYear(year));
    }

    /**
     * The Part X.4 tax (ITA s. 204.91(1)) of each subscriber for each beneficiary of their live plans, paid from the
     * cash account, and the excess remaining at the year's end, each beneficiary's by subscriber. The subscriber's
     * excess is theirs across their plans for the beneficiary, so it is asked once for each, of their first plan for
     * the beneficiary, with the beneficiary's contributions in it and in their other plans on the days they're made
     * (the excess at each month's end reads them: s. 204.9(1), "contributions made in the year and before that time"),
     * not on December 31 as the grants' convention dates them; the excess reads no grant.
     */
    private Map<BeneficiaryState, Map<PersonId, Money>> excessTax(
            YearStep.YearContext context,
            Function<RespPlanState, PersonId> owner,
            BiFunction<RespPlanState, BeneficiaryState, RespRequest.RespRequestBuilder> yearBuilder,
            YearBooks books,
            LocalDate date) {
        Year year = context.year();
        var yearEnd = new LinkedHashMap<BeneficiaryState, Map<PersonId, Money>>();
        var taxBySubscriber = new LinkedHashMap<PersonId, Money>();
        for (var plan : plans.values()) {
            if (plan.terminated) {
                continue;
            }
            PersonId subscriber = owner.apply(plan);
            for (var ben : beneficiariesOf(plan, year)) {
                var bySubscriber = yearEnd.computeIfAbsent(ben, _ -> new LinkedHashMap<>());
                if (bySubscriber.containsKey(subscriber)) {
                    continue;
                }
                var tax = calculator
                        .calculate(yearBuilder
                                .apply(plan, ben)
                                .contributions(contributionDays(plan, ben, year, owner))
                                .otherContributions(otherPlansOnTheirDays(plan, ben, year, owner))
                                .otherRefundsOfPayments(otherRefunds(plan, ben, year, owner))
                                .build())
                        .overContributionTax();
                bySubscriber.put(subscriber, tax.yearEndExcess());
                taxBySubscriber.merge(subscriber, tax.tax(), Money::plus);
            }
        }
        // ITA s. 204.91(4): a deceased subscriber's estate is deemed to be a continuation of the subscriber for each
        // month ending after the death, so their remaining excess continues to be taxed until withdrawn.
        for (var ben : beneficiaries.values()) {
            if (!ben.dependant.isAliveIn(year)) {
                continue;
            }
            for (var entry : ben.excessBySubscriber.entrySet()) {
                PersonId subscriber = entry.getKey();
                Money openingExcess = entry.getValue();
                if (!openingExcess.isPositive()) {
                    continue;
                }
                var bySubscriber = yearEnd.computeIfAbsent(ben, _ -> new LinkedHashMap<>());
                if (bySubscriber.containsKey(subscriber)) {
                    continue;
                }
                var planOpt = plans.values().stream()
                        .filter(p -> !p.terminated
                                && p.account.getBeneficiaryIds().contains(ben.dependant.getId())
                                && p.originalSubscribers.contains(subscriber))
                        .findFirst()
                        .or(() -> plans.values().stream()
                                .filter(p -> !p.terminated
                                        && p.account.getBeneficiaryIds().contains(ben.dependant.getId()))
                                .findFirst());
                if (planOpt.isEmpty()) {
                    continue;
                }
                var plan = planOpt.get();
                var deceasedRefunds = new ArrayList<RespRequest.OtherRefundOfPayments>();
                for (var p : plans.values()) {
                    if (p.originalSubscribers.contains(subscriber)) {
                        for (var refund : p.refunds(ben, year)) {
                            deceasedRefunds.add(RespRequest.OtherRefundOfPayments.builder()
                                    .date(refund.date())
                                    .amount(refund.amount())
                                    .contributionsOfTheYear(refund.ofTheYear())
                                    .contributionsBeforeYearOf16(refund.beforeYearOf16())
                                    .bySubscriber(true)
                                    .build());
                        }
                    }
                }
                var tax = calculator
                        .calculate(yearBuilder
                                .apply(plan, ben)
                                .priorYearEndExcess(openingExcess)
                                .contributions(List.of())
                                .otherContributions(List.of())
                                .withdrawals(List.of())
                                .otherRefundsOfPayments(deceasedRefunds)
                                .build())
                        .overContributionTax();
                bySubscriber.put(subscriber, tax.yearEndExcess());
                taxBySubscriber.merge(subscriber, tax.tax(), Money::plus);
            }
        }
        boolean lastYear = year.equals(context.timeline().getLastYear());
        taxBySubscriber.forEach((subscriber, tax) -> {
            if (!tax.isPositive()) {
                return;
            }
            if (!lastYear) {
                books.person(subscriber).addRespExcessTaxDue(tax);
            } else {
                books.booked()
                        .book(HouseholdFlow.RespExcessTax.builder()
                                .date(date)
                                .amount(tax)
                                .personId(subscriber)
                                .build());
                books.pay(tax, books.cashFlowAccount(), date, FlowOrigin.TAX);
            }
        });
        return yearEnd;
    }

    /**
     * The beneficiary's share of each of the plan's contributions of the year on its day: their share of the year's
     * contributions so far after it less their share before it, so the shares add up to {@link #yearShares}'.
     */
    private List<RespRequest.Contribution> contributionDays(
            RespPlanState plan, BeneficiaryState ben, Year year, Function<RespPlanState, PersonId> owner) {
        var targets = List.copyOf(yearShares(plan, year, owner).keySet());
        int i = targets.indexOf(ben);
        var dated = new ArrayList<RespRequest.Contribution>();
        if (i < 0) {
            return dated;
        }
        Money soFar = Money.ZERO;
        Money shareSoFar = Money.ZERO;
        for (var contribution : plan.contributionDays.getOrDefault(year, List.of())) {
            soFar = soFar.plus(contribution.getAmount());
            Money share = splitEqually(soFar, targets.size()).get(i);
            if (share.isGreaterThan(shareSoFar)) {
                dated.add(RespRequest.Contribution.builder()
                        .date(contribution.getDate())
                        .amount(share.minus(shareSoFar))
                        .build());
            }
            shareSoFar = share;
        }
        return dated;
    }

    /** The beneficiary's contributions of the year in their other live plans on their days, by the subscriber's. */
    private List<RespRequest.OtherContribution> otherPlansOnTheirDays(
            RespPlanState plan, BeneficiaryState ben, Year year, Function<RespPlanState, PersonId> owner) {
        var others = new ArrayList<RespRequest.OtherContribution>();
        for (var other : plans.values()) {
            if (other == plan || other.terminated) {
                continue;
            }
            boolean bySubscriber = owner.apply(other).equals(owner.apply(plan));
            for (var contribution : contributionDays(other, ben, year, owner)) {
                others.add(RespRequest.OtherContribution.builder()
                        .date(contribution.getDate())
                        .amount(contribution.getAmount())
                        .bySubscriber(bySubscriber)
                        .build());
            }
        }
        return others;
    }

    private List<RespRequest.Contribution> contributionDaysUpTo(
            RespPlanState plan,
            BeneficiaryState ben,
            Year year,
            LocalDate date,
            Function<RespPlanState, PersonId> owner) {
        return contributionDays(plan, ben, year, owner).stream()
                .filter(c -> !c.getDate().isAfter(date))
                .toList();
    }

    private List<RespRequest.OtherContribution> otherPlansOnTheirDaysUpTo(
            RespPlanState plan,
            BeneficiaryState ben,
            Year year,
            LocalDate date,
            Function<RespPlanState, PersonId> owner) {
        return otherPlansOnTheirDays(plan, ben, year, owner).stream()
                .filter(c -> !c.getDate().isAfter(date))
                .toList();
    }

    private List<RespRequest.OtherRefundOfPayments> otherRefundsUpTo(
            RespPlanState plan,
            BeneficiaryState ben,
            Year year,
            LocalDate date,
            Function<RespPlanState, PersonId> owner) {
        return otherRefunds(plan, ben, year, owner).stream()
                .filter(r -> !r.getDate().isAfter(date))
                .toList();
    }

    /** A beneficiary's share of a plan's contributions of the year. */
    @lombok.Builder
    private record Share(RespPlanState plan, BeneficiaryState ben, Year year, Money amount) {}

    /**
     * Each live plan's contributions of the year shared equally among its beneficiaries the basic grant is still paid
     * for (all of them when none is), in the plans' order (the accounts').
     */
    private List<Share> shares(Year year, Function<RespPlanState, PersonId> owner) {
        var shares = new ArrayList<Share>();
        for (var plan : plans.values()) {
            if (plan.terminated) {
                continue;
            }
            yearShares(plan, year, owner)
                    .forEach((ben, amount) -> shares.add(Share.builder()
                            .plan(plan)
                            .ben(ben)
                            .year(year)
                            .amount(amount)
                            .build()));
        }
        return shares;
    }

    /**
     * Automatic EAP drawdown policy ({@link RespAccount.EapDrawdown}) in school years: draws EAPs (grants, CLB,
     * accumulated income) into the cash-flow account up to each enrolled student's target while leaving contributions
     * untouched unless the household needs them.
     */
    private void applyAutomaticEapDrawdown(
            Year year, LocalDate date, YearBooks books, Function<RespPlanState, PersonId> owner) {
        Money bpa = taxRules.basicPersonalAmountMax(year, indexation);
        for (var plan : plans.values()) {
            if (plan.terminated || plan.account.getEapDrawdown() == RespAccount.EapDrawdown.MANUAL) {
                continue;
            }
            var enrolled = enrolledBeneficiaries(plan, year).stream()
                    .sorted(Comparator.comparing(b -> b.eapDrawnInYear))
                    .toList();
            if (enrolled.isEmpty()) {
                continue;
            }
            var ledger = books.ledger(plan.account.getId());
            plan.accumulatedIncomePool = ledger.balance()
                    .minus(plan.contributionsPool)
                    .minus(plan.grantPool)
                    .minus(plan.clbPool)
                    .atLeastZero();
            for (var ben : enrolled) {
                Money eapPool = plan.grantPool.plus(plan.clbPool).plus(plan.accumulatedIncomePool);
                if (!eapPool.isPositive()) {
                    break;
                }
                var program = attendanceAt(ben.dependant, year, date) == Dependant.SchoolAttendance.Attendance.FULL_TIME
                        ? EducationalProgram.QUALIFYING
                        : EducationalProgram.SPECIFIED;
                boolean thirteenWeeks =
                        program == EducationalProgram.QUALIFYING && thirteenWeeksFullTime(ben.dependant, date);
                var reqBuilder =
                        withPools(request(plan, ben, year, owner), plan).beneficiaryEligibleForEap(true);
                Money room = calculator.eapRoom(reqBuilder.build(), date, program, thirteenWeeks);
                Money target = plan.account.getEapDrawdown() == RespAccount.EapDrawdown.LOW_INCOME
                        ? bpa.minus(ben.eapDrawnInYear).atLeastZero().min(room).min(eapPool)
                        : room.min(eapPool);
                target = target.min(ledger.balance().atLeastZero());
                if (!target.isPositive()) {
                    continue;
                }
                reqBuilder.withdrawals(List.of(Withdrawal.builder()
                        .date(date)
                        .amount(target)
                        .type(Withdrawal.Type.EAP)
                        .program(program)
                        .enrolledThirteenConsecutiveWeeks(thirteenWeeks)
                        .build()));
                var paid = calculator.calculate(reqBuilder.build()).eapApportionment();
                plan.grantPool = plan.grantPool.minus(paid.cesgPortion()).atLeastZero();
                plan.clbPool = plan.clbPool.minus(paid.clbPortion()).atLeastZero();
                plan.accumulatedIncomePool =
                        plan.accumulatedIncomePool.minus(paid.incomePortion()).atLeastZero();
                ben.eapCesgReceived = ben.eapCesgReceived.plus(paid.cesgPortion());
                ben.eapDrawnInYear = ben.eapDrawnInYear.plus(target);
                ben.eaps.add(
                        RespRequest.OtherEap.builder().date(date).amount(target).build());
                eapIncomeByYear
                        .computeIfAbsent(year, _ -> new HashMap<>())
                        .merge(ben.dependant.getId(), target, Money::plus);
                books.addDependantOtherIncome(year, ben.dependant.getId(), target);
                books.transferTaxFree(
                        ledger,
                        books.cashFlowAccount(),
                        target,
                        date,
                        HouseholdFlow.Reason.PAID_OUT,
                        FlowOrigin.STRATEGY);
            }
        }
    }

    /**
     * The plan's contributions of the year so far, each beneficiary's equal share among those the basic grant is still
     * paid for (all of them eligible for contributions when none is), in the plan's order of them. In a family plan,
     * beneficiaries who attained 31 before the contribution cannot receive contributions (ITA s. 146.1(2)(j)(ii)).
     */
    private Map<BeneficiaryState, Money> yearShares(
            RespPlanState plan, Year year, Function<RespPlanState, PersonId> owner) {
        LocalDate cutoffDate = plan.contributionDays.getOrDefault(year, List.of()).stream()
                .map(RespRequest.Contribution::getDate)
                .min(Comparator.naturalOrder())
                .orElse(year.atDay(1));
        var all = beneficiariesOf(plan, year).stream()
                .filter(b -> eligibleForContribution(plan, b, cutoffDate))
                .toList();
        if (all.isEmpty()) {
            return Map.of();
        }
        var targets = all.stream()
                .filter(b -> calculator
                        .calculate(request(plan, b, year, owner).build())
                        .grants()
                        .basicCesgRoomAvailable()
                        .isPositive())
                .toList();
        if (targets.isEmpty()) {
            targets = all;
        }
        List<Money> amounts = splitEqually(plan.yearContributions.getOrDefault(year, Money.ZERO), targets.size());
        var shares = new LinkedHashMap<BeneficiaryState, Money>();
        for (int i = 0; i < targets.size(); i++) {
            shares.put(targets.get(i), amounts.get(i));
        }
        return shares;
    }

    private static boolean eligibleForContribution(RespPlanState plan, BeneficiaryState ben, LocalDate date) {
        return !plan.account.isFamily()
                || date.isBefore(ben.dependant.getBirthDate().plusYears(31));
    }

    /**
     * Each plan's requests of {@code asked} in turn, in the plans' order, dating every contribution on its actual day:
     * the grant room, the year's most and the lifetime limit are the beneficiary's across plans (CESA s. 5(2), (4);
     * CESR s. 4(1)(d); ITA s. 204.9(1)), so each request carries the beneficiary's shares of the year in their other
     * plans on their days as {@code otherContributions}, with the grants paid on plans walked before it and none yet
     * on those after, and the other plans' refunds as {@code otherRefundsOfPayments}.
     */
    private List<RespResponse> grantResponses(
            List<Share> asked,
            List<Share> all,
            Function<RespPlanState, PersonId> owner,
            Function<Share, RespRequest.RespRequestBuilder> request) {
        var responses = new ArrayList<RespResponse>(asked.size());
        for (var share : asked) {
            var builder = request.apply(share)
                    .contributions(contributionDays(share.plan(), share.ben(), share.year(), owner))
                    .otherContributions(otherPlans(all, responses, share, owner))
                    .otherRefundsOfPayments(otherRefunds(share.plan(), share.ben(), share.year(), owner));
            responses.add(calculator.calculate(builder.build()));
        }
        return responses;
    }

    /**
     * The beneficiary's shares of the year in plans other than the share's, dated on their actual contribution days:
     * with the grants paid on them where {@code responses} holds their response (allocated chronologically across each
     * contribution within the Act's per-contribution ceilings), none where it doesn't yet.
     */
    private List<RespRequest.OtherContribution> otherPlans(
            List<Share> all, List<RespResponse> responses, Share share, Function<RespPlanState, PersonId> owner) {
        var others = new ArrayList<RespRequest.OtherContribution>();
        for (int j = 0; j < all.size(); j++) {
            var other = all.get(j);
            if (other.ben() != share.ben() || other.plan() == share.plan()) {
                continue;
            }
            boolean bySubscriber = owner.apply(other.plan()).equals(owner.apply(share.plan()));
            boolean paid = j < responses.size();
            Money basicLeft = paid ? responses.get(j).grants().basicCesg() : Money.ZERO;
            Money addLeft = paid ? responses.get(j).grants().additionalCesg() : Money.ZERO;
            for (var contribution : contributionDays(other.plan(), other.ben(), other.year(), owner)) {
                Money basicMax = contribution
                        .getAmount()
                        .times(rules.basicCesgRate())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                        .min(rules.annualBasicCesgMax());
                Money addMax = contribution
                        .getAmount()
                        .times(rules.additionalCesgTier1Rate())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                        .min(rules.additionalCesgTier1Max());
                Money basic = basicLeft.min(basicMax);
                Money add = addLeft.min(addMax);
                basicLeft = basicLeft.minus(basic);
                addLeft = addLeft.minus(add);
                others.add(RespRequest.OtherContribution.builder()
                        .date(contribution.getDate())
                        .amount(contribution.getAmount())
                        .basicCesg(basic)
                        .additionalCesg(add)
                        .bySubscriber(bySubscriber)
                        .build());
            }
        }
        return others;
    }

    /** The beneficiary's refunds of the year from their plans other than this one (CESR s. 4(1)(c); s. 204.91). */
    private List<RespRequest.OtherRefundOfPayments> otherRefunds(
            RespPlanState plan, BeneficiaryState ben, Year year, Function<RespPlanState, PersonId> owner) {
        var refunds = new ArrayList<RespRequest.OtherRefundOfPayments>();
        for (var other : plans.values()) {
            if (other == plan) {
                continue;
            }
            boolean bySubscriber = owner.apply(other).equals(owner.apply(plan));
            for (var refund : other.refunds(ben, year)) {
                refunds.add(RespRequest.OtherRefundOfPayments.builder()
                        .date(refund.date())
                        .amount(refund.amount())
                        .contributionsOfTheYear(refund.ofTheYear())
                        .contributionsBeforeYearOf16(refund.beforeYearOf16())
                        .bySubscriber(bySubscriber)
                        .build());
            }
        }
        return refunds;
    }

    /**
     * The beneficiaries' figures carried into the next year, once every plan's grants are known: the lifetime figures
     * with each plan's year added, and from the last of their shares, whose request holds all the others, the unused
     * room and the years of $100 before 16.
     */
    private static void closeGrantYear(List<Share> shares, List<RespResponse> responses) {
        var last = new LinkedHashMap<BeneficiaryState, RespResponse>();
        for (int i = 0; i < shares.size(); i++) {
            var ben = shares.get(i).ben();
            var resp = responses.get(i);
            last.put(ben, resp);
            ben.yearContributed = ben.yearContributed.plus(shares.get(i).amount());
            ben.lifetimeCesg = ben.lifetimeCesg.plus(resp.grants().totalCesg());
            ben.lifetimeClb = ben.lifetimeClb.plus(resp.grants().clb());
        }
        last.forEach((ben, resp) -> {
            ben.lifetimeContributions = resp.planLimits().lifetimeContributionsEnd();
            ben.unusedCesgRoom = resp.grants().unusedBasicCesgRoomEnd();
            ben.yearsWithMin100BeforeAge16 = resp.grants().yearsWithMin100BeforeAge16End();
        });
    }

    /** The plan's end (s. 146.1(2)(i)); the contributions returned to the subscriber. */
    private Money terminatePlan(
            RespPlanState plan, BeneficiaryState ben, HouseholdLedger ledger, YearBooks books, LocalDate date) {
        Year year = Year.from(date);
        PersonId ownerId = ledger.ownerId();
        var owner = owner(books);
        Money balance = ledger.balance();
        // 1. The accumulated income payment makes the grant and CLB accounts repayable (CESR s. 11(3)(c), (4)), on the
        // property's value immediately before it, the plan's balance: the calculator's. The repayment reads nothing of
        // the payment's amount, given here as the balance; step 3 asks with the amount paid.
        var repaid = calculator
                .calculate(withPools(request(plan, ben, year, owner), plan)
                        .withdrawals(List.of(aip(date, balance, balance)))
                        .build())
                .eapApportionment();
        Money grantRepayment =
                repaid.grantRepayment().plus(repaid.clbRepayment()).min(balance);
        if (grantRepayment.isPositive()) {
            books.withdraw(ledger, grantRepayment, date, HouseholdFlow.Reason.PAID_OUT, FlowOrigin.MANDATORY);
            balance = ledger.balance();
        }
        // 2. The contributions back to the subscriber, tax-free.
        Money pseReturn = plan.contributionsPool.min(balance);
        if (pseReturn.isPositive()) {
            books.transferTaxFree(
                    ledger,
                    books.cashFlowAccount(),
                    pseReturn,
                    date,
                    HouseholdFlow.Reason.PAID_OUT,
                    FlowOrigin.MANDATORY);
            balance = ledger.balance();
        }
        // 3. The rest is an accumulated income payment: the full AIP is Part I income (s. 146.1(7.1)); what the
        // subscriber's RRSP deduction reduces (T1172, s. 204.94(2)) rolls into an eligible unconverted RRSP as a
        // regular contribution (s. 146(5)/(5.1)), and the remainder is paid out with Part X.5's tax.
        if (balance.isPositive()) {
            var rrspTarget = plan.account.isRollAipToRrsp()
                    ? books.aipRolloverAccount(
                            ownerId, year, id -> !events.getDeath(id).isBefore(date))
                    : Optional.<HouseholdLedger>empty();
            Money rrspRoom = rrspTarget
                    .flatMap(target -> books.room().findRrspRoom(target))
                    .orElse(Money.ZERO);
            Money priorUsed = aipReductionsUsed.getOrDefault(ownerId, Money.ZERO);
            var aipTax = calculator
                    .calculate(request(plan, ben, year, owner)
                            .withdrawals(List.of(aip(date, balance, null)))
                            .eligibleForAipRrspRollover(rrspTarget.isPresent())
                            .aipRrspRolloverDeducted(balance.min(rrspRoom))
                            .priorAipRrspReductionsUsed(priorUsed)
                            .build())
                    .aipTax();
            aipIncomeByYear.computeIfAbsent(year, _ -> new HashMap<>()).merge(ownerId, balance, Money::plus);
            if (aipTax.additionalTax().isPositive()) {
                aipAdditionalTaxByYear
                        .computeIfAbsent(year, _ -> new HashMap<>())
                        .merge(ownerId, aipTax.additionalTax(), Money::plus);
            }
            Money rolledToRrsp = aipTax.rrspRolloverReduction();
            aipTerminationsByYear
                    .computeIfAbsent(year, _ -> new HashMap<>())
                    .computeIfAbsent(ownerId, _ -> new ArrayList<>())
                    .add(AipTermination.builder()
                            .plan(plan)
                            .ben(ben)
                            .owner(owner)
                            .date(date)
                            .aipAmount(balance)
                            .rolledToRrsp(rolledToRrsp)
                            .priorReductionsUsed(priorUsed)
                            .build());
            if (rolledToRrsp.isPositive()) {
                books.transferTaxFree(
                        ledger,
                        rrspTarget.orElseThrow(),
                        rolledToRrsp,
                        date,
                        HouseholdFlow.Reason.AIP_ROLLOVER,
                        FlowOrigin.MANDATORY);
                aipReductionsUsed.merge(ownerId, rolledToRrsp, Money::plus);
            }
            Money unrolledAip = ledger.balance();
            if (unrolledAip.isPositive()) {
                books.transferTaxFree(
                        ledger,
                        books.cashFlowAccount(),
                        unrolledAip,
                        date,
                        HouseholdFlow.Reason.PAID_OUT,
                        FlowOrigin.MANDATORY);
            }
        }
        plan.contributionsPool = Money.ZERO;
        plan.assistedPool = Money.ZERO;
        plan.grantPool = Money.ZERO;
        plan.clbPool = Money.ZERO;
        plan.accumulatedIncomePool = Money.ZERO;
        plan.terminated = true;
        return pseReturn;
    }

    /** An accumulated income payment, with the property's value immediately before it where it is read. */
    private static Withdrawal aip(LocalDate date, Money amount, @Nullable Money propertyFairMarketValue) {
        return Withdrawal.builder()
                .date(date)
                .amount(amount)
                .type(Withdrawal.Type.AIP)
                .propertyFairMarketValue(propertyFairMarketValue)
                .build();
    }

    boolean hasAipIn(Year year) {
        var terms = aipTerminationsByYear.get(year);
        return terms != null && !terms.isEmpty();
    }

    /**
     * ITA s. 204.94(2) C(a): recomputes Part X.5 additional tax for {@code personId} in {@code year} using the actual
     * RRSP deduction claimed on Part I for the year (capped at what was rolled over to the RRSP). Returns whether
     * {@code aipAdditionalTaxByYear} changed.
     */
    boolean reconcileAipTax(Year year, PersonId personId, Money actualRrspDeduction) {
        var byPerson = aipTerminationsByYear.get(year);
        if (byPerson == null) {
            return false;
        }
        var terminations = byPerson.get(personId);
        if (terminations == null || terminations.isEmpty()) {
            return false;
        }
        Money remainingDeduction = actualRrspDeduction;
        Money runningPriorUsed = terminations.getFirst().priorReductionsUsed();
        Money totalAdditionalTax = Money.ZERO;
        for (var term : terminations) {
            Money deductedForPlan = remainingDeduction.min(term.rolledToRrsp());
            remainingDeduction = remainingDeduction.minus(deductedForPlan);
            var aipTax = calculator
                    .calculate(request(term.plan(), term.ben(), year, term.owner())
                            .withdrawals(List.of(aip(term.date(), term.aipAmount(), null)))
                            .eligibleForAipRrspRollover(term.rolledToRrsp().isPositive())
                            .aipRrspRolloverDeducted(deductedForPlan)
                            .priorAipRrspReductionsUsed(runningPriorUsed)
                            .build())
                    .aipTax();
            totalAdditionalTax = totalAdditionalTax.plus(aipTax.additionalTax());
            runningPriorUsed = runningPriorUsed.plus(aipTax.rrspRolloverReduction());
        }
        aipReductionsUsed.put(personId, runningPriorUsed);
        var taxMap = aipAdditionalTaxByYear.computeIfAbsent(year, _ -> new HashMap<>());
        Money previous = taxMap.getOrDefault(personId, Money.ZERO);
        if (totalAdditionalTax.isPositive()) {
            taxMap.put(personId, totalAdditionalTax);
        } else {
            taxMap.remove(personId);
        }
        return !previous.equals(totalAdditionalTax);
    }

    Map<PersonId, Money> eapIn(Year year) {
        return Map.copyOf(eapIncomeByYear.getOrDefault(year, Map.of()));
    }

    Map<PersonId, Money> aipIn(Year year) {
        return Map.copyOf(aipIncomeByYear.getOrDefault(year, Map.of()));
    }

    Money aipIncome(Year year, PersonId personId) {
        return aipIncomeByYear.getOrDefault(year, Map.of()).getOrDefault(personId, Money.ZERO);
    }

    Money aipAdditionalTax(Year year, PersonId personId) {
        return aipAdditionalTaxByYear.getOrDefault(year, Map.of()).getOrDefault(personId, Money.ZERO);
    }

    /** The plan's beneficiaries born by and alive in the year. */
    private List<BeneficiaryState> beneficiariesOf(RespPlanState plan, Year year) {
        return plan.account.getBeneficiaryIds().stream()
                .map(beneficiaries::get)
                .filter(b -> b != null && b.dependant.ageIn(year) >= 0 && b.dependant.isAliveIn(year))
                .toList();
    }

    /**
     * The plan the beneficiary's learning bonds are paid into, one at a time (CESA s. 6(1), ESDC's guide 6.2.4): the
     * first of their live plans in the accounts' order (a convention: the plan states no designation).
     */
    private Optional<RespPlanState> clbPlan(BeneficiaryState ben) {
        return plans.values().stream()
                .filter(plan ->
                        !plan.terminated && plan.account.getBeneficiaryIds().contains(ben.dependant.getId()))
                .findFirst();
    }

    /**
     * The beneficiary's year in the plan: its lifetime figures, the plan's subscriber's excess for them remaining at
     * the end of the year before, the EAPs paid them, no contribution or withdrawal.
     */
    private RespRequest.RespRequestBuilder request(
            RespPlanState plan, BeneficiaryState ben, Year year, Function<RespPlanState, PersonId> owner) {
        return RespRequests.forYear(
                year,
                RespRequests.Carried.builder()
                        .birthDate(ben.dependant.getBirthDate())
                        .planOpenedYear(plan.openedYear)
                        .specifiedPlan(plan.account.isSpecifiedPlan())
                        .priorLifetimeContributions(ben.lifetimeContributions)
                        .priorYearEndExcess(ben.excessBySubscriber.getOrDefault(owner.apply(plan), Money.ZERO))
                        .contributionsBeforeYearOf16NotWithdrawn(ben.contributionsBeforeYearOf16)
                        .priorUnusedCesgRoom(ben.unusedCesgRoom)
                        .priorLifetimeCesg(ben.lifetimeCesg)
                        .priorLifetimeClb(ben.lifetimeClb)
                        .yearsWithMin100BeforeAge16(ben.yearsWithMin100BeforeAge16)
                        .assistedContributionsWithdrawnInTwoPrecedingYears(
                                ben.assistedWithdrawn.contains(year.minusYears(1))
                                        || ben.assistedWithdrawn.contains(year.minusYears(2)))
                        .otherAssistedContributionsWithdrawalDate(ben.assistedWithdrawals.stream()
                                .filter(w -> !w.accountId().equals(plan.account.getId())
                                        && Year.from(w.date()).equals(year))
                                .map(AssistedWithdrawal::date)
                                .min(Comparator.naturalOrder())
                                .orElse(null))
                        .priorEapCesg(ben.eapCesgReceived)
                        .clbDesignatedPlan(clbPlan(ben).filter(plan::equals).isPresent())
                        .siblingsOnly(areSiblings(plan))
                        .qualifiedDependants(qualifiedDependants(year))
                        .otherEaps(ben.eaps)
                        .prices(prices)
                        .build());
    }

    /** CESR ss. 4(2), 6(1)(d): single-beneficiary plan or every pair of beneficiaries shares at least one parent. */
    private boolean areSiblings(RespPlanState plan) {
        var ids = plan.account.getBeneficiaryIds();
        if (ids.size() <= 1) {
            return true;
        }
        for (int i = 0; i < ids.size(); i++) {
            var parentsA = events.parentsOf(ids.get(i));
            for (int j = i + 1; j < ids.size(); j++) {
                var parentsB = events.parentsOf(ids.get(j));
                if (parentsA.stream().noneMatch(parentsB::contains)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * CESA s. 6(2.1): number of qualified dependants in the household during the July benefit year (alive and under 18
     * at the start of the benefit year, or born during it), at least 1.
     */
    private int qualifiedDependants(Year year) {
        LocalDate july1 = LocalDate.of(year.getValue(), Month.JULY, 1);
        LocalDate june30 = july1.plusYears(1).minusDays(1);
        int count = 0;
        for (var dep : allDependants) {
            if (dep.getType() != Dependant.Type.CHILD) {
                continue;
            }
            if (dep.getBirthDate().isAfter(june30) || !dep.isAliveAfter(july1.minusDays(1))) {
                continue;
            }
            if (dep.getBirthDate().plusYears(18).isAfter(july1)) {
                count++;
            }
        }
        return Math.max(1, count);
    }

    /**
     * The beneficiary's year with the plan's refunds of it, for the grants on December 31: each refund their share of
     * it, with what it returns of their contributions of the year and before the year of 16, on their equal share of
     * the grant account and assisted contributions immediately before the first, so the calculator takes from it the
     * contributions it returned (CESR s. 4(1)), nets them from s. 4(1)(c) and bars the additional amount from the first
     * that took assisted contributions (s. 4(3)). A year with a refund has no beneficiary at school, so no EAP.
     */
    private RespRequest.RespRequestBuilder yearRequest(
            RespPlanState plan, BeneficiaryState ben, Year year, Function<RespPlanState, PersonId> owner) {
        var request = request(plan, ben, year, owner);
        var before = plan.poolsBeforeRefunds.get(year);
        if (before == null) {
            return request;
        }
        var bens = beneficiariesOf(plan, year);
        int i = bens.indexOf(ben);
        return request.grantAccountBalance(
                        splitEqually(before.grant(), bens.size()).get(i))
                .assistedContributionsBalance(
                        splitEqually(before.assisted(), bens.size()).get(i))
                .beneficiaryEligibleForEap(false)
                .withdrawals(withdrawalsOf(plan, ben, year));
    }

    /** The plan's pools, for a withdrawal's apportionment and repayment (CESR ss. 10, 11). */
    private static RespRequest.RespRequestBuilder withPools(
            RespRequest.RespRequestBuilder request, RespPlanState plan) {
        return request.grantAccountBalance(plan.grantPool)
                .clbAccountBalance(plan.clbPool)
                .accumulatedIncomeBalance(plan.accumulatedIncomePool)
                .assistedContributionsBalance(plan.assistedPool);
    }

    /**
     * The dependant's attendance in the month of the day, full time before part time; out of school that month, the
     * year's (the program they're enrolled in at the payment, s. 146.1(2)(g.1)(i)).
     */
    private static Dependant.SchoolAttendance.Attendance attendanceAt(Dependant dependant, Year year, LocalDate day) {
        var month = YearMonth.from(day);
        var inMonth = dependant.getSchool().stream()
                .filter(t -> !month.isBefore(t.getFrom()) && !month.isAfter(t.getTo()))
                .map(Dependant.SchoolAttendance::getAttendance)
                .min(Comparator.naturalOrder());
        return inMonth.or(() -> dependant.attendanceIn(year)).orElseThrow();
    }

    /**
     * s. 146.1(2)(g.1)(ii)(A)(I): enrolled full time throughout at least 13 consecutive weeks in the 12 months ending
     * at the day, the school's months taken whole and adjoining ones as one run.
     */
    private static boolean thirteenWeeksFullTime(Dependant dependant, LocalDate day) {
        var terms = dependant.getSchool().stream()
                .filter(t -> t.getAttendance() == Dependant.SchoolAttendance.Attendance.FULL_TIME)
                .sorted(Comparator.comparing(Dependant.SchoolAttendance::getFrom))
                .toList();
        var runs = new ArrayList<LocalDate[]>();
        for (var term : terms) {
            LocalDate start = term.getFrom().atDay(1);
            LocalDate end = term.getTo().atEndOfMonth();
            if (!runs.isEmpty() && !start.isAfter(runs.getLast()[1].plusDays(1))) {
                var last = runs.getLast();
                last[1] = end.isAfter(last[1]) ? end : last[1];
            } else {
                runs.add(new LocalDate[] {start, end});
            }
        }
        LocalDate windowStart = day.minusYears(1).plusDays(1);
        return runs.stream().anyMatch(run -> longEnough(run[0], run[1], windowStart, day));
    }

    private static boolean longEnough(LocalDate start, LocalDate end, LocalDate windowStart, LocalDate day) {
        LocalDate from = start.isBefore(windowStart) ? windowStart : start;
        LocalDate to = end.isAfter(day) ? day : end;
        return !to.isBefore(from) && ChronoUnit.DAYS.between(from, to) + 1 >= 13L * 7;
    }

    private static List<Money> splitEqually(Money total, int n) {
        if (n <= 1) {
            return n == 0 ? List.of() : List.of(total);
        }
        var shares = new ArrayList<Money>(n);
        Money distributed = Money.ZERO;
        for (int i = 0; i < n; i++) {
            Money share = (i == n - 1)
                    ? total.minus(distributed)
                    : total.dividedBy(n).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            shares.add(share);
            distributed = distributed.plus(share);
        }
        return shares;
    }

    @lombok.RequiredArgsConstructor
    private static final class RespPlanState {
        final RespAccount account;
        final Year openedYear;
        /** Every subscriber who held this plan at start (for ITA s. 204.91(4) deceased excess continuation). */
        final Set<PersonId> originalSubscribers = new HashSet<>();

        Money contributionsPool = Money.ZERO;
        /** The contributions a CES grant was paid on (CESR s. 1), withdrawn first (s. 2(a)). */
        Money assistedPool = Money.ZERO;

        Money grantPool = Money.ZERO;
        Money clbPool = Money.ZERO;
        Money accumulatedIncomePool = Money.ZERO;
        final Map<Year, Money> yearContributions = new HashMap<>();
        /** The year's contributions on their days, in the order made. */
        final Map<Year, List<RespRequest.Contribution>> contributionDays = new HashMap<>();
        /** The pools immediately before the year's first refund of contributions. */
        final Map<Year, Pools> poolsBeforeRefunds = new HashMap<>();
        /** The year's refunds, each beneficiary's share with what it returns of their contributions. */
        final Map<Year, Map<PersonId, List<BenRefund>>> yearRefunds = new HashMap<>();
        /** Cumulative grant repayment computed by the walk so far during the year. */
        final Map<Year, Money> yearGrantRepaidWalk = new HashMap<>();
        /** Grant repayment cash actually withdrawn from the ledger during the year. */
        final Map<Year, Money> yearGrantRepaidCash = new HashMap<>();
        /** Total contribution refunds withdrawn during the year. */
        final Map<Year, Money> yearTotalRefunded = new HashMap<>();

        boolean terminated;

        List<BenRefund> refunds(BeneficiaryState ben, Year year) {
            return yearRefunds.getOrDefault(year, Map.of()).getOrDefault(ben.dependant.getId(), List.of());
        }

        /** What the plan's refunds of the year returned of the beneficiary's contributions of the year in it. */
        Money ownReturned(BeneficiaryState ben, Year year) {
            return refunds(ben, year).stream().map(BenRefund::ofTheYear).collect(Money.summing());
        }

        PlanSnapshot snapshot() {
            return new PlanSnapshot(
                    contributionsPool,
                    assistedPool,
                    grantPool,
                    clbPool,
                    accumulatedIncomePool,
                    terminated,
                    new HashMap<>(yearContributions),
                    copyContributionDays(contributionDays),
                    new HashMap<>(poolsBeforeRefunds),
                    copyYearRefunds(yearRefunds),
                    new HashMap<>(yearGrantRepaidWalk),
                    new HashMap<>(yearGrantRepaidCash),
                    new HashMap<>(yearTotalRefunded));
        }

        void restore(PlanSnapshot snapshot) {
            contributionsPool = snapshot.contributionsPool;
            assistedPool = snapshot.assistedPool;
            grantPool = snapshot.grantPool;
            clbPool = snapshot.clbPool;
            accumulatedIncomePool = snapshot.accumulatedIncomePool;
            terminated = snapshot.terminated;
            yearContributions.clear();
            yearContributions.putAll(snapshot.yearContributions);
            contributionDays.clear();
            contributionDays.putAll(copyContributionDays(snapshot.contributionDays));
            poolsBeforeRefunds.clear();
            poolsBeforeRefunds.putAll(snapshot.poolsBeforeRefunds);
            yearRefunds.clear();
            yearRefunds.putAll(copyYearRefunds(snapshot.yearRefunds));
            yearGrantRepaidWalk.clear();
            yearGrantRepaidWalk.putAll(snapshot.yearGrantRepaidWalk);
            yearGrantRepaidCash.clear();
            yearGrantRepaidCash.putAll(snapshot.yearGrantRepaidCash);
            yearTotalRefunded.clear();
            yearTotalRefunded.putAll(snapshot.yearTotalRefunded);
        }

        private static Map<Year, List<RespRequest.Contribution>> copyContributionDays(
                Map<Year, List<RespRequest.Contribution>> source) {
            var copy = new HashMap<Year, List<RespRequest.Contribution>>(source.size());
            source.forEach((year, list) -> copy.put(year, new ArrayList<>(list)));
            return copy;
        }

        private static Map<Year, Map<PersonId, List<BenRefund>>> copyYearRefunds(
                Map<Year, Map<PersonId, List<BenRefund>>> source) {
            var copy = new HashMap<Year, Map<PersonId, List<BenRefund>>>(source.size());
            source.forEach((year, byBen) -> {
                var inner = new HashMap<PersonId, List<BenRefund>>(byBen.size());
                byBen.forEach((benId, list) -> inner.put(benId, new ArrayList<>(list)));
                copy.put(year, inner);
            });
            return copy;
        }

        @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
        private static final class PlanSnapshot {
            private final Money contributionsPool;
            private final Money assistedPool;
            private final Money grantPool;
            private final Money clbPool;
            private final Money accumulatedIncomePool;
            private final boolean terminated;
            private final Map<Year, Money> yearContributions;
            private final Map<Year, List<RespRequest.Contribution>> contributionDays;
            private final Map<Year, Pools> poolsBeforeRefunds;
            private final Map<Year, Map<PersonId, List<BenRefund>>> yearRefunds;
            private final Map<Year, Money> yearGrantRepaidWalk;
            private final Map<Year, Money> yearGrantRepaidCash;
            private final Map<Year, Money> yearTotalRefunded;
        }
    }

    @lombok.Builder
    private record Pools(Money grant, Money assisted) {}

    /** A beneficiary's share of a refund of the plan's: what it returns of their contributions (CESR s. 4(1)(c)). */
    @lombok.Builder
    private record BenRefund(
            LocalDate date, Money amount, Money ofTheYear, Money beforeYearOf16, Withdrawal.Type type) {}

    /** A refund of a plan of the beneficiary's that withdrew assisted contributions (CESR s. 4(3)). */
    @lombok.Builder
    private record AssistedWithdrawal(AccountId accountId, LocalDate date) {}

    @lombok.RequiredArgsConstructor
    private static final class BeneficiaryState {
        final Dependant dependant;
        /** The year they attain 16, CESR s. 4(1)(c)'s first age (RespRules.age16And17Ages). */
        final Year yearOf16;

        Money lifetimeContributions = Money.ZERO;

        /**
         * Each subscriber's excess for them remaining at the end of the year before (ITA s. 204.91(1): the gross
         * cumulative excess less the portion withdrawn), theirs across their plans.
         */
        final Map<PersonId, Money> excessBySubscriber = new HashMap<>();

        /**
         * CESR s. 4(1)(c)(i), at the beginning of the year: the opening's and the shares of the years before the year
         * of 16, less what refunds returned of them.
         */
        Money contributionsBeforeYearOf16 = Money.ZERO;

        /** The contributions from the year of 16 on, not withdrawn, at the beginning of the year. */
        Money contributionsFromYearOf16 = Money.ZERO;

        /** The years assisted contributions were withdrawn from a plan of theirs other than as s. 4(3) excepts. */
        final Set<Year> assistedWithdrawn = new HashSet<>();

        /** The projection's own such withdrawals, by plan and day: another plan's bars this one's from its day. */
        final List<AssistedWithdrawal> assistedWithdrawals = new ArrayList<>();

        /** The year's share of contributions, and what its refunds returned: of the year's own, before 16, from 16. */
        Money yearContributed = Money.ZERO;

        Money beforeYearOf16Returned = Money.ZERO;
        Money fromYearOf16Returned = Money.ZERO;

        Money unusedCesgRoom = Money.ZERO;
        Money lifetimeCesg = Money.ZERO;
        Money lifetimeClb = Money.ZERO;
        int yearsWithMin100BeforeAge16;
        Money eapCesgReceived = Money.ZERO;
        /** EAPs paid to this beneficiary in the current calendar year (for low-income EAP targeting). */
        Money eapDrawnInYear = Money.ZERO;
        /** Every EAP paid them, the limits' periods' (s. 146.1(2)(g.1)(ii)). */
        final List<RespRequest.OtherEap> eaps = new ArrayList<>();

        /** Before the year they attain 16 (CESR s. 4(1)(c)): its contributions are made before it. */
        boolean beforeYearOf16(Year year) {
            return year.isBefore(yearOf16);
        }

        /**
         * A refund of the plan's contributions, {@code share} of it theirs, of which {@code own} returns their
         * contributions of the year in the plan: what it returns of their contributions before and from the year of 16,
         * the latest first (a convention: CESR s. 2 orders assisted before unassisted, not years), those before the
         * year of 16 counted against s. 4(1)(c)(i)'s figure; {@code contributed} their contributions of the year so
         * far, in all their plans.
         */
        BenRefund returns(Year year, LocalDate date, Money share, Money own, Money contributed, Withdrawal.Type type) {
            var refund =
                    BenRefund.builder().date(date).amount(share).ofTheYear(own).type(type);
            if (beforeYearOf16(year)) {
                Money returned = share.min(contributionsBeforeYearOf16
                        .plus(contributed)
                        .minus(beforeYearOf16Returned)
                        .atLeastZero());
                beforeYearOf16Returned = beforeYearOf16Returned.plus(returned);
                return refund.beforeYearOf16(Money.ZERO).build();
            }
            Money fromSixteen = share.min(contributionsFromYearOf16
                    .plus(contributed)
                    .minus(fromYearOf16Returned)
                    .atLeastZero());
            Money before = share.minus(fromSixteen)
                    .min(contributionsBeforeYearOf16.minus(beforeYearOf16Returned))
                    .atLeastZero();
            fromYearOf16Returned = fromYearOf16Returned.plus(fromSixteen);
            beforeYearOf16Returned = beforeYearOf16Returned.plus(before);
            return refund.beforeYearOf16(before).build();
        }

        /** December 31, after the grants: the year's contributions and returns carried into the next year's figures. */
        void closeYear(Year year) {
            if (beforeYearOf16(year)) {
                contributionsBeforeYearOf16 = contributionsBeforeYearOf16
                        .plus(yearContributed)
                        .minus(beforeYearOf16Returned)
                        .atLeastZero();
            } else {
                contributionsFromYearOf16 = contributionsFromYearOf16
                        .plus(yearContributed)
                        .minus(fromYearOf16Returned)
                        .atLeastZero();
                contributionsBeforeYearOf16 = contributionsBeforeYearOf16
                        .minus(beforeYearOf16Returned)
                        .atLeastZero();
            }
            yearContributed = Money.ZERO;
            beforeYearOf16Returned = Money.ZERO;
            fromYearOf16Returned = Money.ZERO;
            eapDrawnInYear = Money.ZERO;
        }

        BeneficiarySnapshot snapshot() {
            return new BeneficiarySnapshot(
                    lifetimeContributions,
                    new HashMap<>(excessBySubscriber),
                    contributionsBeforeYearOf16,
                    contributionsFromYearOf16,
                    new HashSet<>(assistedWithdrawn),
                    new ArrayList<>(assistedWithdrawals),
                    yearContributed,
                    beforeYearOf16Returned,
                    fromYearOf16Returned,
                    unusedCesgRoom,
                    lifetimeCesg,
                    lifetimeClb,
                    yearsWithMin100BeforeAge16,
                    eapCesgReceived,
                    eapDrawnInYear,
                    new ArrayList<>(eaps));
        }

        void restore(BeneficiarySnapshot snapshot) {
            lifetimeContributions = snapshot.lifetimeContributions;
            excessBySubscriber.clear();
            excessBySubscriber.putAll(snapshot.excessBySubscriber);
            contributionsBeforeYearOf16 = snapshot.contributionsBeforeYearOf16;
            contributionsFromYearOf16 = snapshot.contributionsFromYearOf16;
            assistedWithdrawn.clear();
            assistedWithdrawn.addAll(snapshot.assistedWithdrawn);
            assistedWithdrawals.clear();
            assistedWithdrawals.addAll(snapshot.assistedWithdrawals);
            yearContributed = snapshot.yearContributed;
            beforeYearOf16Returned = snapshot.beforeYearOf16Returned;
            fromYearOf16Returned = snapshot.fromYearOf16Returned;
            unusedCesgRoom = snapshot.unusedCesgRoom;
            lifetimeCesg = snapshot.lifetimeCesg;
            lifetimeClb = snapshot.lifetimeClb;
            yearsWithMin100BeforeAge16 = snapshot.yearsWithMin100BeforeAge16;
            eapCesgReceived = snapshot.eapCesgReceived;
            eapDrawnInYear = snapshot.eapDrawnInYear;
            eaps.clear();
            eaps.addAll(snapshot.eaps);
        }

        @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
        private static final class BeneficiarySnapshot {
            private final Money lifetimeContributions;
            private final Map<PersonId, Money> excessBySubscriber;
            private final Money contributionsBeforeYearOf16;
            private final Money contributionsFromYearOf16;
            private final Set<Year> assistedWithdrawn;
            private final List<AssistedWithdrawal> assistedWithdrawals;
            private final Money yearContributed;
            private final Money beforeYearOf16Returned;
            private final Money fromYearOf16Returned;
            private final Money unusedCesgRoom;
            private final Money lifetimeCesg;
            private final Money lifetimeClb;
            private final int yearsWithMin100BeforeAge16;
            private final Money eapCesgReceived;
            private final Money eapDrawnInYear;
            private final List<RespRequest.OtherEap> eaps;
        }
    }

    Snapshot snapshot() {
        if (plans.isEmpty()) {
            return Snapshot.EMPTY;
        }
        var planSnapshots = new LinkedHashMap<AccountId, RespPlanState.PlanSnapshot>(plans.size());
        plans.forEach((id, plan) -> planSnapshots.put(id, plan.snapshot()));
        var benSnapshots = new LinkedHashMap<PersonId, BeneficiaryState.BeneficiarySnapshot>(beneficiaries.size());
        beneficiaries.forEach((id, ben) -> benSnapshots.put(id, ben.snapshot()));
        return new Snapshot(
                planSnapshots,
                benSnapshots,
                new HashMap<>(aipReductionsUsed),
                copyByYear(eapIncomeByYear),
                copyByYear(aipIncomeByYear),
                copyByYear(aipAdditionalTaxByYear),
                copyTerminationsByYear(aipTerminationsByYear));
    }

    void restore(Snapshot snapshot) {
        if (plans.isEmpty()) {
            return;
        }
        plans.forEach((id, plan) -> plan.restore(getRequired(snapshot.plans, id)));
        beneficiaries.forEach((id, ben) -> ben.restore(getRequired(snapshot.beneficiaries, id)));
        aipReductionsUsed.clear();
        aipReductionsUsed.putAll(snapshot.aipReductionsUsed);
        eapIncomeByYear.clear();
        eapIncomeByYear.putAll(copyByYear(snapshot.eapIncomeByYear));
        aipIncomeByYear.clear();
        aipIncomeByYear.putAll(copyByYear(snapshot.aipIncomeByYear));
        aipAdditionalTaxByYear.clear();
        aipAdditionalTaxByYear.putAll(copyByYear(snapshot.aipAdditionalTaxByYear));
        aipTerminationsByYear.clear();
        aipTerminationsByYear.putAll(copyTerminationsByYear(snapshot.aipTerminationsByYear));
    }

    private static Map<Year, Map<PersonId, Money>> copyByYear(Map<Year, Map<PersonId, Money>> source) {
        var copy = new HashMap<Year, Map<PersonId, Money>>(source.size());
        source.forEach((year, byPerson) -> copy.put(year, new HashMap<>(byPerson)));
        return copy;
    }

    private static Map<Year, Map<PersonId, List<AipTermination>>> copyTerminationsByYear(
            Map<Year, Map<PersonId, List<AipTermination>>> source) {
        var copy = new HashMap<Year, Map<PersonId, List<AipTermination>>>(source.size());
        source.forEach((year, byPerson) -> {
            var inner = new HashMap<PersonId, List<AipTermination>>(byPerson.size());
            byPerson.forEach((id, list) -> inner.put(id, new ArrayList<>(list)));
            copy.put(year, inner);
        });
        return copy;
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Snapshot {
        private static final Snapshot EMPTY =
                new Snapshot(Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of());

        private final Map<AccountId, RespPlanState.PlanSnapshot> plans;
        private final Map<PersonId, BeneficiaryState.BeneficiarySnapshot> beneficiaries;
        private final Map<PersonId, Money> aipReductionsUsed;
        private final Map<Year, Map<PersonId, Money>> eapIncomeByYear;
        private final Map<Year, Map<PersonId, Money>> aipIncomeByYear;
        private final Map<Year, Map<PersonId, Money>> aipAdditionalTaxByYear;
        private final Map<Year, Map<PersonId, List<AipTermination>>> aipTerminationsByYear;
    }
}
