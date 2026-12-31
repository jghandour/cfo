package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Comparator.comparing;

import com.jagsits.financial.common.DatePeriod;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.registered.RrspCalculator;
import com.jagsits.financial.personal.registered.RrspCalculator.DeductionLimit;
import com.jagsits.financial.personal.registered.RrspCalculator.RrspResponse;
import com.jagsits.financial.personal.registered.RrspRequest;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * What it carries from one year's response to the next year's request is each person's unused room, the contributions
 * not yet deducted and the undeducted premiums (s. 204.2(1.2)), the next year's deduction limit the response states,
 * which caps the next year's deposits before they're asked, and the Home Buyers' Plan's and the Lifelong Learning
 * Plan's periods (s. 146.01, 146.02): each year it designates their minimum repayments out of the year's contributions,
 * as far as they reach (the projection's choice: the least that leaves no shortfall), and the calculator's shortfall
 * and the balances included at departure or death are the year's RRSP income.
 */
final class RrspRoomBook implements RoomBook<RoomBook.RrspStatement> {

    private final Earnings earnings;
    private final LifeEvents events;
    private final Function<Year, Province> householdProvince;
    private final Map<PersonId, ResidenceInCanada> residence = new HashMap<>();
    private final RrspCalculator calculator;
    private final InflationIndexRequest wages;
    private final Year startYear;
    private final List<PersonId> everyone;
    private final Map<PersonId, Money> limit = new HashMap<>();

    private final Map<PersonId, Money> undeducted = new HashMap<>();
    private final Map<PersonId, Money> premiums = new HashMap<>();
    /** Only the people with a balance: the plans' state at the year's start. */
    private final Map<PersonId, RrspRequest.HomeBuyersPlan> homeBuyersPlans = new HashMap<>();

    private final Map<PersonId, RrspRequest.LifelongLearningPlan> lifelongLearningPlans = new HashMap<>();

    /**
     * The year's plans of a survivor who elects with a spouse's legal representatives (s. 146.01(7), 146.02(7)): their
     * own at the year's start, or one opened by it, with the amount deemed received at the death.
     */
    private final Map<PersonId, RrspRequest.HomeBuyersPlan> survivorsHomeBuyersPlans = new HashMap<>();

    private final Map<PersonId, RrspRequest.LifelongLearningPlan> survivorsLifelongLearningPlans = new HashMap<>();
    private final Map<PersonId, Set<Year>> llpStudentYearsThisYear = new HashMap<>();

    /** As last year's response stated it (in the start year, asked). */
    private final Map<PersonId, DeductionLimit> openingCache = new HashMap<>();

    private final Map<PersonId, RrspRequest> preparedAsked = new HashMap<>();
    /** As booked, before the plans' repayments are designated in it. */
    private final Map<PersonId, RrspRequest> preparedBooked = new HashMap<>();

    private final Map<PersonId, RrspResponse> prepared = new HashMap<>();
    private final Map<PersonId, RrspResponse> excess = new HashMap<>();
    private final Map<PersonId, Money> contributed = new HashMap<>();
    private final Map<PersonId, Money> deducted = new HashMap<>();
    private final Map<PersonId, Money> excessTax = new HashMap<>();

    private Year year;
    private boolean firstYear;

    RrspRoomBook(
            Earnings earnings,
            LifeEvents events,
            Function<Year, Province> householdProvince,
            RrspCalculator calculator,
            InflationIndexRequest wages,
            List<? extends Person> people,
            Year startYear) {
        this.year = startYear;
        this.startYear = startYear;
        this.firstYear = true;
        this.earnings = earnings;
        this.events = events;
        this.householdProvince = householdProvince;
        this.calculator = calculator;
        this.wages = wages;
        this.everyone = people.stream().map(Person::getId).toList();
        for (var person : people) {
            switch (person) {
                case Taxpayer taxpayer -> {
                    var opening = taxpayer.getOpening();
                    limit.put(person.getId(), opening.getRrspRoom());
                    undeducted.put(person.getId(), opening.getUnusedRrspContributions());
                    premiums.put(person.getId(), opening.getUndeductedRrspPremiums());
                    var hbp = RepaymentPlanOpenings.homeBuyersPlan(opening);
                    if (hbp != null) {
                        homeBuyersPlans.put(person.getId(), hbp);
                    }
                    var llp = RepaymentPlanOpenings.lifelongLearningPlan(opening);
                    if (llp != null) {
                        lifelongLearningPlans.put(person.getId(), llp);
                    }
                    residence.put(person.getId(), ResidenceInCanada.of(taxpayer));
                }
                case Dependant _ -> {
                    limit.put(person.getId(), Money.ZERO);
                    undeducted.put(person.getId(), Money.ZERO);
                    premiums.put(person.getId(), Money.ZERO);
                }
            }
        }
    }

    @Override
    public void startYear(Year year) {
        this.year = year;
        this.firstYear = year.equals(startYear);
        prepared.clear();
        survivorsHomeBuyersPlans.clear();
        survivorsLifelongLearningPlans.clear();
        preparedAsked.clear();
        preparedBooked.clear();
        excess.clear();
        contributed.clear();
        deducted.clear();
        excessTax.clear();
        llpStudentYearsThisYear.clear();
        everyone.forEach(id -> {
            contributed.put(id, Money.ZERO);
            deducted.put(id, Money.ZERO);
            excessTax.put(id, Money.ZERO);
        });
    }

    /**
     * The person's year as carried in: last year's unused room, earned income and pension adjustment (none in the
     * start year: its room is all in rrspRoom), the contributions not yet deducted and the undeducted premiums, and the
     * year's own earned income and pension adjustment, which next year's limit reads.
     */
    private RrspRequest.RrspRequestBuilder asked(Person person) {
        var id = person.getId();
        Province province = switch (person) {
            case Taxpayer taxpayer -> taxpayer.provinceIn(year);
            case Dependant _ -> householdProvince.apply(year);
        };
        var request = RrspRequests.forYear(
                person.getBirthDate(),
                province,
                year,
                RrspRequests.Carried.builder()
                        .unusedRoom(getRequired(limit, id))
                        .unusedContributions(getRequired(undeducted, id))
                        .undeductedPremiums(getRequired(premiums, id))
                        .lastYearEarnedIncome(
                                firstYear
                                        ? RrspRequests.earnedIncome(Money.ZERO, Money.ZERO)
                                        : earnedIncome(year.minusYears(1), id))
                        .lastYearPensionAdjustment(
                                firstYear ? Money.ZERO : earnings.pensionAdjustment(year.minusYears(1), id))
                        .earnedIncome(earnedIncome(year, id))
                        .pensionAdjustment(earnings.pensionAdjustment(year, id))
                        .wages(wages)
                        .build());
        var hbp = survivorsHomeBuyersPlans.getOrDefault(id, homeBuyersPlans.get(id));
        var llp = survivorsLifelongLearningPlans.getOrDefault(id, lifelongLearningPlans.get(id));
        if (hbp != null || llp != null) {
            boolean elects = electingSurvivor(id) != null;
            request.homeBuyersPlan(
                            hbp == null
                                    ? null
                                    : hbp.toBuilder().spouseElects(elects).build())
                    .lifelongLearningPlan(
                            llp == null
                                    ? null
                                    : llp.toBuilder().spouseElects(elects).build())
                    .dateOfDeath(deathIn(person))
                    .departureFromCanada(departureIn(id));
        }
        return request;
    }

    /**
     * The spouse who, with the legal representatives, elects under s. 146.01(7) and 146.02(7) where the person dies in
     * the year with a plan: one who outlives them, resident in Canada immediately before the death. The projection
     * always elects where it can (its choice: the balance is carried to the survivor's period, not income on the final
     * return).
     */
    private @Nullable PersonId electingSurvivor(PersonId id) {
        LocalDate death = events.deathIn(id, year);
        boolean hasPlan = homeBuyersPlans.containsKey(id)
                || lifelongLearningPlans.containsKey(id)
                || survivorsHomeBuyersPlans.containsKey(id)
                || survivorsLifelongLearningPlans.containsKey(id);
        if (death == null || !hasPlan) {
            return null;
        }
        return events.findSpouseAtDeath(id, year)
                .filter(spouse -> {
                    LocalDate theirs = events.deathIn(spouse, year);
                    return (theirs == null || theirs.isAfter(death))
                            && getRequired(residence, spouse).residentImmediatelyBefore(death);
                })
                .orElse(null);
    }

    /**
     * The survivor's plans with the amounts the person's year deems them to receive at the death (s. 146.01(7)(b),
     * 146.02(7)(b)): added to their own open period, whose completion date or designated person stands ((7)(c)(i),
     * (d)), or opening one, the year its first, with the person's completion date ((7)(c)(ii)) or, for the LLP, the
     * survivor as the designated person ((7)(c)).
     */
    private void deemToSurvivor(PersonId id, RrspResponse response) {
        var survivor = electingSurvivor(id);
        if (survivor == null) {
            return;
        }
        LocalDate death = Objects.requireNonNull(events.deathIn(id, year));
        var hbp = response.homeBuyersPlan();
        if (hbp != null && hbp.deemedReceivedBySpouse().isPositive()) {
            var own = homeBuyersPlans.get(survivor);
            var base = own != null
                    ? own.toBuilder()
                    : RrspRequest.HomeBuyersPlan.builder()
                            .participationPeriodStart(year)
                            .completionDate(Objects.requireNonNullElse(
                                    hbp.completionDate(),
                                    getRequired(homeBuyersPlans, id).getCompletionDate()));
            survivorsHomeBuyersPlans.put(
                    survivor,
                    base.eligibleAmountAtSpousesDeath(RrspRequest.Payment.builder()
                                    .date(death)
                                    .amount(hbp.deemedReceivedBySpouse())
                                    .build())
                            .build());
        } else {
            // A year asked again that deems nothing leaves the survivor's own plan as it was.
            survivorsHomeBuyersPlans.remove(survivor);
        }
        var llp = response.lifelongLearningPlan();
        if (llp != null && llp.deemedReceivedBySpouse().isPositive()) {
            var own = lifelongLearningPlans.get(survivor);
            var base = own != null
                    ? own.toBuilder()
                    : RrspRequest.LifelongLearningPlan.builder().participationPeriodStart(year);
            survivorsLifelongLearningPlans.put(
                    survivor,
                    base.eligibleAmountAtSpousesDeath(RrspRequest.Payment.builder()
                                    .date(death)
                                    .amount(llp.deemedReceivedBySpouse())
                                    .build())
                            .build());
        } else {
            survivorsLifelongLearningPlans.remove(survivor);
        }
    }

    /** The day in the year they cease to reside in Canada (s. 146.01(5), 146.02(5)), if they do. */
    private @Nullable LocalDate departureIn(PersonId id) {
        var res = residence.get(id);
        if (res == null) {
            return null;
        }
        return res.nonResidentPeriodsIn(year).stream()
                .map(DatePeriod::getFrom)
                .filter(from -> Year.from(from).equals(year))
                .findFirst()
                .orElse(null);
    }

    private @Nullable LocalDate deathIn(Person person) {
        return switch (person) {
            case Taxpayer _ -> events.deathIn(person.getId(), year);
            case Dependant dep ->
                dep.findLastYear().filter(year::equals).map(Years::lastDay).orElse(null);
        };
    }

    private boolean isAlive(Person person) {
        return switch (person) {
            case Taxpayer _ -> events.isAlive(person.getId(), year);
            case Dependant dep -> dep.isAliveIn(year) && dep.ageIn(year) >= 0;
        };
    }

    /**
     * The year's request with each plan's minimum repayment designated out of the year's contributions to the person's
     * own plans (s. 146.01(3)(a)), the earliest first (a payment's part designated is the projection's choice; the
     * HBP's before the LLP's), as far as they reach.
     */
    private RrspRequest designated(RrspRequest request, RrspResponse response) {
        var hbp = response.homeBuyersPlan();
        var llp = response.lifelongLearningPlan();
        Money forHbp = hbp == null ? Money.ZERO : hbp.minimumRepayment();
        Money forLlp = llp == null ? Money.ZERO : llp.minimumRepayment();
        if (!forHbp.isPositive() && !forLlp.isPositive()) {
            return request;
        }
        var contributions = new ArrayList<RrspRequest.Contribution>();
        for (var c : request.getContributions().stream()
                .sorted(comparing(RrspRequest.Contribution::getDate))
                .toList()) {
            if (c.isSpousal()) {
                contributions.add(c);
                continue;
            }
            Money h = forHbp.min(c.getAmount());
            Money l = forLlp.min(c.getAmount().minus(h));
            forHbp = forHbp.minus(h);
            forLlp = forLlp.minus(l);
            contributions.add(c.toBuilder()
                    .homeBuyersPlanRepayment(h)
                    .lifelongLearningPlanRepayment(l)
                    .build());
        }
        return request.toBuilder().contributions(contributions).build();
    }

    /**
     * What the HBP and the LLP include in the year's income (T1 line 12900): the shortfall (s. 146.01(4), 146.02(4))
     * and the balances at departure or death ((5), (6)), as the year's response states them.
     */
    Money repaymentPlanIncome(PersonId personId) {
        var response = prepared.get(personId);
        if (response == null) {
            return Money.ZERO;
        }
        Money income = Money.ZERO;
        var hbp = response.homeBuyersPlan();
        if (hbp != null) {
            income = income.plus(hbp.shortfall()).plus(hbp.departureIncome()).plus(hbp.deathIncome());
        }
        var llp = response.lifelongLearningPlan();
        if (llp != null) {
            income = income.plus(llp.shortfall()).plus(llp.departureIncome()).plus(llp.deathIncome());
        }
        for (var w : response.withdrawals()) {
            income = income.plus(w.income());
        }
        return income;
    }

    private RrspRequest.EarnedIncome earnedIncome(Year year, PersonId id) {
        return RrspRequests.earnedIncome(
                earnings.earned(year, id),
                earnings.cppDisability(year, id),
                earnings.rentalIncome(year, id),
                earnings.businessIncome(year, id),
                earnings.businessLoss(year, id));
    }

    private DeductionLimit opening(Person person) {
        return openingCache.computeIfAbsent(
                person.getId(), _ -> calculator.calculate(asked(person).build()).deductionLimit());
    }

    /**
     * This year's booked RRSP activity by person.
     *
     * @param contributions personId, month → this year's contributions in that month (own and group RRSPs, spousal
     *     RRSPs they contributed to)
     * @param qualifying personId, month → of those, the qualifying group plan amounts (s. 204.2(1.31))
     * @param spousal personId, month → of those, the ones to a spousal RRSP
     * @param received personId, month → what they received out of their RRSPs and RRIFs in that month as income
     */
    @Builder(toBuilder = true)
    record YearActivity(
            BiFunction<PersonId, Month, Money> contributions,
            BiFunction<PersonId, Month, Money> qualifying,
            BiFunction<PersonId, Month, Money> spousal,
            BiFunction<PersonId, Month, Money> received,
            Function<PersonId, List<RrspRequest.Withdrawal>> planWithdrawals,
            Function<PersonId, Set<Year>> llpStudentYears) {
        YearActivity {
            Objects.requireNonNull(contributions);
            Objects.requireNonNull(qualifying);
            Objects.requireNonNull(spousal);
            Objects.requireNonNull(received);
            Objects.requireNonNull(planWithdrawals);
            Objects.requireNonNull(llpStudentYears);
        }
    }

    /** Asked again only when what's booked changed. */
    void prepare(List<? extends Person> people, YearActivity activity) {
        // The year's deaths first, in their order: a survivor's year takes the amount deemed received at one.
        var inTurn = people.stream()
                .sorted(comparing(person -> Objects.requireNonNullElse(deathIn(person), LocalDate.MAX)))
                .toList();
        for (var person : inTurn) {
            var id = person.getId();
            var studentYears = activity.llpStudentYears().apply(id);
            if (!studentYears.isEmpty()) {
                llpStudentYearsThisYear.put(id, Set.copyOf(studentYears));
            } else {
                llpStudentYearsThisYear.remove(id);
            }
            var built = booked(person, activity);
            if (Objects.equals(built, preparedBooked.get(id))) {
                continue;
            }
            preparedBooked.put(id, built);
            var response = calculator.calculate(built);
            if (response.homeBuyersPlan() != null || response.lifelongLearningPlan() != null) {
                built = designated(built, response);
                response = calculator.calculate(built);
            }
            preparedAsked.put(id, built);
            prepared.put(id, response);
            deemToSurvivor(id, response);
            // The year's premiums: a payment's part designated as a repayment is none (s. 146(1) "premium"), and uses
            // no room.
            contributed.put(
                    id,
                    response.deduction()
                            .contributionsAvailable()
                            .plus(response.deduction().withdrawnWithin90Days())
                            .minus(getRequired(undeducted, id)));
        }
    }

    /**
     * The person's year with what's booked of it: the contributions by month, apart as their kinds ask, and receipts.
     */
    private RrspRequest booked(Person person, YearActivity activity) {
        var id = person.getId();
        var request = asked(person);
        var withdrawals = activity.planWithdrawals().apply(id);
        var studentYears = activity.llpStudentYears().apply(id);
        if (!withdrawals.isEmpty()) {
            request.withdrawals(withdrawals).dateOfDeath(deathIn(person)).departureFromCanada(departureIn(id));
        }
        if (!studentYears.isEmpty()) {
            var llp = survivorsLifelongLearningPlans.getOrDefault(id, lifelongLearningPlans.get(id));
            if (llp != null) {
                boolean elects = electingSurvivor(id) != null;
                var combinedStudentYears = new HashSet<Year>(llp.getQualifyingStudentYears());
                combinedStudentYears.addAll(studentYears);
                request.lifelongLearningPlan(llp.toBuilder()
                        .spouseElects(elects)
                        .qualifyingStudentYears(Set.copyOf(combinedStudentYears))
                        .build());
            }
        }
        // Only a payment to one's own plan can be designated a repayment, so with a plan the spousal ones are
        // apart.
        boolean apart = homeBuyersPlans.containsKey(id)
                || lifelongLearningPlans.containsKey(id)
                || survivorsHomeBuyersPlans.containsKey(id)
                || survivorsLifelongLearningPlans.containsKey(id)
                || !withdrawals.isEmpty();
        var yearContributions = new ArrayList<RrspRequest.Contribution>();
        var otherIncomeReceived = new ArrayList<RrspRequest.Payment>();
        for (Month month : Month.values()) {
            Money group = activity.qualifying().apply(id, month);
            Money toSpouse = apart ? activity.spousal().apply(id, month) : Money.ZERO;
            Money paid = activity.contributions().apply(id, month).minus(group).minus(toSpouse);
            if (toSpouse.isPositive()) {
                yearContributions.add(RrspRequest.Contribution.builder()
                        .date(year.atMonth(month).atDay(1))
                        .amount(toSpouse)
                        .spousal(true)
                        .build());
            }
            if (!paid.equals(Money.ZERO)) {
                yearContributions.add(RrspRequest.Contribution.builder()
                        .date(year.atMonth(month).atDay(1))
                        .amount(paid)
                        .build());
            }
            if (!group.equals(Money.ZERO)) {
                yearContributions.add(RrspRequest.Contribution.builder()
                        .date(year.atMonth(month).atDay(1))
                        .amount(group)
                        .qualifyingGroupPlan(true)
                        .build());
            }
            Money out = activity.received().apply(id, month);
            if (!out.equals(Money.ZERO)) {
                otherIncomeReceived.add(RrspRequest.Payment.builder()
                        .date(year.atMonth(month).atDay(1))
                        .amount(out)
                        .build());
            }
        }
        if (!yearContributions.isEmpty()) {
            request.contributions(yearContributions);
        }
        if (!otherIncomeReceived.isEmpty()) {
            request.otherIncomeReceived(otherIncomeReceived);
        }
        return request.build();
    }

    /** The year's response, each plan's minimum repayment designated where the person has a plan. */
    private RrspResponse designatedResponse(RrspRequest built) {
        var response = calculator.calculate(built);
        if (response.homeBuyersPlan() == null && response.lifelongLearningPlan() == null) {
            return response;
        }
        return calculator.calculate(designated(built, response));
    }

    /** Schedule 7 line 10, asked as the year is, the plans' repayments designated. */
    Money contributionsAvailable(
            Person person,
            BiFunction<PersonId, Month, Money> contributions,
            BiFunction<PersonId, Month, Money> qualifying,
            BiFunction<PersonId, Month, Money> spousal,
            Function<PersonId, List<RrspRequest.Withdrawal>> planWithdrawals,
            Function<PersonId, Set<Year>> llpStudentYears) {
        var built = booked(
                person,
                YearActivity.builder()
                        .contributions(contributions)
                        .qualifying(qualifying)
                        .spousal(spousal)
                        .received((_, _) -> Money.ZERO)
                        .planWithdrawals(planWithdrawals)
                        .llpStudentYears(llpStudentYears)
                        .build());
        return designatedResponse(built).deduction().contributionsAvailable();
    }

    RrspResponse compute(RrspRequest request) {
        return calculator.calculate(request);
    }

    /** None in the start year (its room is in rrspRoom). */
    Money newRoom(Person person) {
        return opening(person).newRoom();
    }

    /**
     * The room the person has left now: their deduction limit, less the contributions not yet deducted (earlier
     * years' and this year's so far); never below zero.
     */
    Money remaining(Person person, Money contributedSoFar) {
        return opening(person)
                .availableContributionRoom()
                .minus(contributedSoFar)
                .atLeastZero();
    }

    /** Schedule 7 line 17. */
    Money deductible(PersonId personId) {
        var response = prepared.get(personId);
        return response == null ? Money.ZERO : response.deduction().deductible();
    }

    Map<PersonId, Money> excessTax(List<? extends Person> people, int firstMonth) {
        var owed = new LinkedHashMap<PersonId, Money>();
        for (var person : people) {
            var id = person.getId();
            var response = getRequired(prepared, id);
            excess.put(id, response);
            Money tax = Money.ZERO;
            if (isAlive(person)) {
                for (var month : response.excess().months()) {
                    if (month.month().getMonthValue() >= firstMonth) {
                        tax = tax.plus(month.tax());
                    }
                }
            }
            excessTax.put(id, tax);
            if (tax.isPositive()) {
                owed.put(id, tax);
            }
        }
        return owed;
    }

    /**
     * Records the year's deductions and carries forward the room, the contributions, the premiums and next year's
     * deduction limit the calculator leaves; the year is asked again only for a deduction less than all that can be,
     * which the prepared year claims.
     */
    void commit(List<? extends Person> people, Map<PersonId, ReturnAmounts> income) {
        for (var person : people) {
            var id = person.getId();
            Money deduction = income.getOrDefault(id, ReturnAmounts.NONE).rrspDeduction();
            deducted.put(id, deduction);
            var all = getRequired(excess, id);
            var closed = deduction.equals(all.deduction().deduction())
                    ? all
                    : calculator.calculate(getRequired(preparedAsked, id).toBuilder()
                            .deduction(deduction)
                            .build());
            limit.put(id, closed.deduction().unusedRoom());
            undeducted.put(id, closed.deduction().carriedForward());
            carryPlans(id, closed);
            premiums.put(id, closed.excess().undeductedPremiumsCarriedForward());
            openingCache.put(id, closed.nextYearDeductionLimit());
        }
    }

    /**
     * The plans' periods at next year's start: the year's designation and inclusions added to B and C; a period whose
     * balance is nil is over.
     */
    private void carryPlans(PersonId id, RrspResponse closed) {
        var hbp = survivorsHomeBuyersPlans.getOrDefault(id, homeBuyersPlans.get(id));
        var hbpYear = closed.homeBuyersPlan();
        if (hbpYear != null) {
            if (hbpYear.balanceAtYearEnd().isPositive()
                    && !hbpYear.deemedReceivedBySpouse().isPositive()) {
                Money priorReceived = hbp == null
                        ? Money.ZERO
                        : hbp.getEligibleAmountsReceived()
                                .plus(hbp.findEligibleAmountAtSpousesDeath()
                                        .map(RrspRequest.Payment::getAmount)
                                        .orElse(Money.ZERO));
                LocalDate completionDate = Objects.requireNonNull(Objects.requireNonNullElse(
                        hbpYear.completionDate(), hbp == null ? null : hbp.getCompletionDate()));
                homeBuyersPlans.put(
                        id,
                        RrspRequest.HomeBuyersPlan.builder()
                                .eligibleAmountsReceived(priorReceived.plus(hbpYear.eligibleAmounts()))
                                .completionDate(completionDate)
                                .participationPeriodStart(hbp != null ? hbp.getParticipationPeriodStart() : year)
                                .repaymentsDesignated((hbp == null ? Money.ZERO : hbp.getRepaymentsDesignated())
                                        .plus(hbpYear.designatedRepayment()))
                                .amountsIncluded((hbp == null ? Money.ZERO : hbp.getAmountsIncluded())
                                        .plus(hbpYear.shortfall())
                                        .plus(hbpYear.departureIncome())
                                        .plus(hbpYear.deathIncome()))
                                .build());
            } else {
                homeBuyersPlans.remove(id);
            }
        }
        var llp = survivorsLifelongLearningPlans.getOrDefault(id, lifelongLearningPlans.get(id));
        var llpYear = closed.lifelongLearningPlan();
        if (llpYear != null) {
            if (llpYear.balanceAtYearEnd().isPositive()
                    && !llpYear.deemedReceivedBySpouse().isPositive()) {
                Money priorReceived = llp == null
                        ? Money.ZERO
                        : llp.getEligibleAmountsReceived()
                                .plus(llp.findEligibleAmountAtSpousesDeath()
                                        .map(RrspRequest.Payment::getAmount)
                                        .orElse(Money.ZERO));
                Year start = Objects.requireNonNullElse(
                        llpYear.participationPeriodStart(), llp == null ? year : llp.getParticipationPeriodStart());
                var designated = Objects.requireNonNullElse(
                        llpYear.designatedPerson(),
                        llp == null ? RrspRequest.DesignatedPerson.INDIVIDUAL : llp.getDesignatedPerson());
                var studentYears = new HashSet<Year>(llp == null ? Set.of() : llp.getQualifyingStudentYears());
                studentYears.addAll(llpStudentYearsThisYear.getOrDefault(id, Set.of()));
                lifelongLearningPlans.put(
                        id,
                        RrspRequest.LifelongLearningPlan.builder()
                                .eligibleAmountsReceived(priorReceived.plus(llpYear.eligibleAmounts()))
                                .participationPeriodStart(start)
                                .designatedPerson(designated)
                                .qualifyingStudentYears(studentYears)
                                .repaymentsDesignated((llp == null ? Money.ZERO : llp.getRepaymentsDesignated())
                                        .plus(llpYear.designatedRepayment()))
                                .amountsIncluded((llp == null ? Money.ZERO : llp.getAmountsIncluded())
                                        .plus(llpYear.shortfall())
                                        .plus(llpYear.departureIncome())
                                        .plus(llpYear.deathIncome()))
                                .build());
            } else {
                lifelongLearningPlans.remove(id);
            }
        }
    }

    @Override
    public RrspStatement room(PersonId personId) {
        var withContributions = getRequired(prepared, personId);
        var over = getRequired(excess, personId).excess();
        Money paidIn = getRequired(contributed, personId);
        Money newRoom = withContributions.deductionLimit().newRoom();
        Money openingRoom = withContributions.deductionLimit().openingRoom();
        var december = over.months().getLast();
        return RrspStatement.builder()
                .opening(openingRoom)
                .newRoom(newRoom)
                .contributed(paidIn)
                .roomRemaining(openingRoom.plus(newRoom).minus(paidIn))
                // The cumulative excess (s. 204.2(1.1)) is on the undeducted premiums, what was received out taken off.
                .excess(december.excess())
                .overContributionTax(getRequired(excessTax, personId))
                .deducted(getRequired(deducted, personId))
                .carriedForward(getRequired(undeducted, personId))
                .build();
    }

    Snapshot snapshot() {
        return new Snapshot(
                new HashMap<>(limit),
                new HashMap<>(undeducted),
                new HashMap<>(premiums),
                new HashMap<>(homeBuyersPlans),
                new HashMap<>(lifelongLearningPlans),
                new HashMap<>(openingCache));
    }

    void restore(Snapshot snapshot) {
        limit.clear();
        limit.putAll(snapshot.limit);
        undeducted.clear();
        undeducted.putAll(snapshot.undeducted);
        premiums.clear();
        premiums.putAll(snapshot.premiums);
        homeBuyersPlans.clear();
        homeBuyersPlans.putAll(snapshot.homeBuyersPlans);
        lifelongLearningPlans.clear();
        lifelongLearningPlans.putAll(snapshot.lifelongLearningPlans);
        openingCache.clear();
        openingCache.putAll(snapshot.openingCache);
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Snapshot {
        private final Map<PersonId, Money> limit;
        private final Map<PersonId, Money> undeducted;
        private final Map<PersonId, Money> premiums;
        private final Map<PersonId, RrspRequest.HomeBuyersPlan> homeBuyersPlans;
        private final Map<PersonId, RrspRequest.LifelongLearningPlan> lifelongLearningPlans;
        private final Map<PersonId, DeductionLimit> openingCache;
    }
}
