package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.personal.tax.T1Income;
import com.jagsits.financial.personal.tax.WorkersBenefitAdvancesPaid;
import com.jagsits.financial.planning.investment.PropertyTrades;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * An earlier year's superficial losses once more trades are known (ITA s. 54): its corporations' that year, and
 * January's (the 30 days after a December sale). What's now denied beyond what its return did is reworked into that
 * return and the ones after it (their carry-forwards), the tax that adds and the workers benefit it takes away paid
 * with the next balance as a reassessment; the cost base of what replaced the loss moves by it, a corporation's as its next year starts.
 */
final class SuperficialRework {

    private SuperficialRework() {}

    /**
     * @param knownBy the year at whose end the rework is known, from which the benefits on its year read it
     * @param redetermined what the benefits {@code knownBy} paid on {@code year} as their base year owe, given each
     *     person's return as assessed before the rework
     * @param settledReturns {@code knownBy}'s returns as already settled (a rework at its very end, once the
     *     corporations' trades are in), or null when {@code knownBy}'s return has not been settled yet
     */
    static Reassessment rework(
            HouseholdState state,
            Year year,
            Year knownBy,
            Redetermination redetermined,
            @Nullable Map<PersonId, ReturnAmounts> settledReturns) {
        var trades = state.plan.trades();
        var change = trades.householdChange(year);
        if (change.isEmpty()) {
            return Reassessment.NONE;
        }
        var changes =
                lossChanges(change, (account, owner, bond) -> state.lossAttributionWeights(year, account, owner, bond));
        var more = changes.isEmpty() ? Reassessment.NONE : state.plan.tax().rework(year, changes);
        var alreadyAdded = state.takePriorCostAdded(year);
        var others = new LinkedHashMap<PropertyTrades.Held, SortedMap<LocalDate, Money>>();
        var targets = new LinkedHashSet<>(change.toCostBaseByOwnerOn().keySet());
        targets.addAll(alreadyAdded.keySet());
        for (var target : targets) {
            var days = change.toCostBaseByOwnerOn().getOrDefault(target, Collections.emptySortedMap());
            if (!state.ledgers.containsKey(target.held().account())) {
                days.forEach((day, amount) -> others.computeIfAbsent(target.held(), _ -> new TreeMap<>())
                        .merge(day, amount, Money::plus));
                continue;
            }
            Money prior = Money.sum(List.copyOf(alreadyAdded
                    .getOrDefault(target, Collections.emptySortedMap())
                    .values()));
            Money rest = Money.sum(List.copyOf(days.values())).minus(prior);
            if (!rest.isZero()) {
                getRequired(state.ledgers, target.held().account())
                        .addToCostBase(
                                target.held(), target.owner().findPerson().orElse(null), rest);
            }
        }
        trades.forOthers(others);
        return recorded(state, year, knownBy, redetermined, settledReturns, more);
    }

    @FunctionalInterface
    interface LossAttribution {
        @Nullable
        Map<PersonId, Money> weights(AccountId account, PersonId owner, boolean bond);
    }

    /**
     * Routes {@code change}'s denied share and bond losses through {@code attribution} (ITA ss. 74.2(1)(b), (e),
     * 75(2)) into per-person Schedule 3 return adjustments (line 13200 for shares/units, line 15300 for bonds).
     */
    static Map<PersonId, ReturnAmounts> lossChanges(PropertyTrades.Denied change, LossAttribution attribution) {
        var sharesGains = new LinkedHashMap<PersonId, Money>();
        var bondsGains = new LinkedHashMap<PersonId, Money>();
        var accountOwners = new LinkedHashSet<>(change.losses().keySet());
        accountOwners.addAll(change.bondLosses().keySet());
        for (var accountOwner : accountOwners) {
            var personOpt = accountOwner.owner().findPerson();
            if (personOpt.isEmpty()) {
                continue;
            }
            PersonId owner = personOpt.get();
            Money bonds = change.bondLosses().getOrDefault(accountOwner, Money.ZERO);
            Money shares =
                    change.losses().getOrDefault(accountOwner, Money.ZERO).minus(bonds);
            addAttributed(attribution, accountOwner.account(), owner, false, shares, sharesGains);
            addAttributed(attribution, accountOwner.account(), owner, true, bonds, bondsGains);
        }
        var people = new LinkedHashSet<>(sharesGains.keySet());
        people.addAll(bondsGains.keySet());
        var changes = new LinkedHashMap<PersonId, ReturnAmounts>();
        for (var person : people) {
            Money shares = sharesGains.getOrDefault(person, Money.ZERO);
            Money bonds = bondsGains.getOrDefault(person, Money.ZERO);
            if (!shares.isZero() || !bonds.isZero()) {
                changes.put(
                        person,
                        ReturnAmounts.builder()
                                .lines(T1Income.builder()
                                        .sharesGainOrLoss(shares)
                                        .bondsGainOrLoss(bonds)
                                        .build())
                                .build());
            }
        }
        return changes;
    }

    private static void addAttributed(
            LossAttribution attribution,
            AccountId account,
            PersonId owner,
            boolean bond,
            Money amount,
            Map<PersonId, Money> totals) {
        if (amount.isZero()) {
            return;
        }
        var weights = attribution.weights(account, owner, bond);
        if (weights != null && !weights.isEmpty()) {
            var figures = new LinkedHashMap<PersonId, WorkingMoney>();
            weights.forEach((person, w) -> figures.put(person, w.toWorking()));
            amount.sharedAmongByFigures(figures).forEach((person, part) -> {
                if (!part.isZero()) {
                    totals.merge(person, part, Money::plus);
                }
            });
        } else {
            totals.merge(owner, amount, Money::plus);
        }
    }

    /**
     * A year's returns reassessed with what each person's now adds to them ({@code changes}), as {@link #recorded}
     * records it: a capital dividend the corporation's year found past its CDA paid taxable instead (s. 83(2)(a)).
     */
    static Reassessment reassessed(
            HouseholdState state,
            Year year,
            Year knownBy,
            Redetermination redetermined,
            @Nullable Map<PersonId, ReturnAmounts> settledReturns,
            Map<PersonId, ReturnAmounts> changes) {
        if (changes.isEmpty()) {
            return Reassessment.NONE;
        }
        return recorded(
                state,
                year,
                knownBy,
                redetermined,
                settledReturns,
                state.plan.tax().rework(year, changes));
    }

    /**
     * Each reworked return's income as assessed, recorded for the benefits paid on it; where the rework is known the
     * year after (or at the end of the year itself, its return settled), the benefits it redetermines.
     */
    private static Reassessment recorded(
            HouseholdState state,
            Year year,
            Year knownBy,
            Redetermination redetermined,
            @Nullable Map<PersonId, ReturnAmounts> settledReturns,
            Reassessment more) {
        var before = new LinkedHashMap<PersonId, AssessedIncome>();
        var advanceBefore = new LinkedHashMap<PersonId, Money>();
        var incomes = state.baseYearIncomes;
        more.assessed().forEach((person, income) -> {
            // As the benefits knownBy paid were paid on it, so a second rework known the same year's end is
            // redetermined with the first, the $2 tests on the year's whole excess.
            incomes.asKnownBy(knownBy.minusYears(1))
                    .calendarYear(person, year)
                    .ifPresent(was -> before.put(person, was));
            advanceBefore.put(person, januaryAdvance(state, person, knownBy));
            var latest = incomes.asKnownBy(knownBy).calendarYear(person, year).orElse(null);
            incomes.reassessed(
                    year,
                    knownBy,
                    person,
                    income.toBuilder()
                            .gisIncome(gisIncome(state, year, person, latest, more))
                            .build());
        });
        if (!year.plusYears(1).equals(knownBy) || more.assessed().isEmpty()) {
            return more;
        }
        var reworked = more.toBuilder().benefits(beyondEarlier(state, year, redetermined.owed(year, before)));
        if (settledReturns != null) {
            // knownBy's advances, redetermined, are what its returns read: line 41500 and s. 120.4(3)'s B, its tax
            // reworked with them.
            var tax = state.plan.tax();
            var advances = totalAdvances(state, knownBy);
            var refiled = tax.reworkAdvances(knownBy, advances);
            reworked.tax(merged(more.tax(), refiled.tax()));
            // Under CREDIT_FIRST the new B moves the s. 20(12) deduction, so knownBy's net income and the benefit its
            // settlement paid: the benefit taken back with the tax, and knownBy's return recorded as now assessed for
            // the benefits and advances read on it.
            reworked.paymentsDeemed(merged(more.paymentsDeemed(), refiled.paymentsDeemed()));
            refiled.assessed().forEach((person, income) -> {
                var latest =
                        incomes.asKnownBy(knownBy).calendarYear(person, knownBy).orElse(null);
                var now = income.toBuilder()
                        .gisIncome(gisIncome(state, knownBy, person, latest, refiled))
                        .build();
                if (!now.equals(latest)) {
                    incomes.reassessed(knownBy, knownBy, person, now);
                }
            });
            reworked.januaryAdvance(januaryAdvanceRedetermined(state, advanceBefore, knownBy));
            // Step 6's line 43500 as the returns are now filed, what line 41500 moves in it (s. 117(2.1)) and, under
            // CREDIT_FIRST, the tax the s. 20(12) deduction it moves leaves.
            var payable = tax.byPerson(knownBy, settledReturns);
            var refiledPayable = new LinkedHashMap<PersonId, Money>();
            refiled.tax().keySet().forEach(person -> refiledPayable.put(person, getRequired(payable, person)));
            reworked.totalPayable(refiledPayable);
            reworked.workersBenefitAdvances(advances);
        }
        return reworked.build();
    }

    /**
     * The reworked return as the GIS reads it (OAS Act s. 2 "income", "computed in accordance with the Income Tax
     * Act"): its net income and the dividend tax credit it leaves unused as now assessed, and so the return without
     * employment or pension income (s. 14(2)(c)) where the one before it was worked out apart; what was received in
     * the year (the OAS pension, the supplements, employment income and its contributions, pension income) as it was.
     */
    private static GisRequest.@Nullable BaseYearReturn gisIncome(
            HouseholdState state, Year year, PersonId person, @Nullable AssessedIncome latest, Reassessment more) {
        var was = latest == null ? null : latest.gisIncome();
        if (was == null || !more.returns().containsKey(person)) {
            return null;
        }
        var tax = state.plan.tax();
        var filed = TaxAtYearEnd.AsFiled.builder()
                .netIncome(getRequired(tax.netIncomes(year, more.returns()), person))
                .unusedDividendTaxCredit(getRequired(tax.unusedDividendTaxCredits(year, more.returns()), person))
                .build();
        boolean apart = !was.findNetIncomeWithoutEmploymentBusinessOrPension()
                        .orElse(was.getNetIncome())
                        .equals(was.getNetIncome())
                || !was.getUnusedDividendTaxCreditWithoutEmploymentBusinessOrPension()
                        .equals(was.getUnusedDividendTaxCredit());
        var without = apart
                ? TaxAtYearEnd.withoutEmploymentBusinessOrPension(tax, year, person, more.returns(), filed)
                : filed;
        return was.toBuilder()
                .netIncome(filed.netIncome())
                .unusedDividendTaxCredit(filed.unusedDividendTaxCredit())
                .netIncomeWithoutEmploymentBusinessOrPension(without.netIncome())
                .unusedDividendTaxCreditWithoutEmploymentBusinessOrPension(without.unusedDividendTaxCredit())
                .build();
    }

    /**
     * Of each reworked person's overpayments on {@code baseYear} as paid, what the reworks of it before this one hadn't
     * found already.
     */
    private static Map<PersonId, BenefitOverpayments> beyondEarlier(
            HouseholdState state, Year baseYear, Map<PersonId, BenefitOverpayments> all) {
        var owed = new LinkedHashMap<PersonId, BenefitOverpayments>();
        all.forEach((person, overpaid) -> {
            var ledger = getRequired(state.people, person);
            var more = overpaid.minus(ledger.overpaid(baseYear));
            ledger.recordOverpaid(baseYear, overpaid);
            if (!more.isNone()) {
                owed.put(person, more);
            }
        });
        return owed;
    }

    /**
     * The next January's advance is a sixth of the benefit as redetermined (ITA s. 122.72(1)), where the year's line
     * 41500 has it as it was: what it moves by.
     */
    private static Map<PersonId, Money> januaryAdvanceRedetermined(
            HouseholdState state, Map<PersonId, Money> advanceBefore, Year year) {
        var moved = new LinkedHashMap<PersonId, Money>();
        advanceBefore.forEach((person, was) -> {
            Money change = januaryAdvance(state, person, year).minus(was);
            if (!change.isZero()) {
                moved.put(person, change);
            }
        });
        return moved;
    }

    private static Money januaryAdvance(HouseholdState state, PersonId person, Year year) {
        return WorkersBenefitAdvanceSchedule.advances(
                        state.baseYearIncomes, person, year, state.plan.events().getDeath(person))
                .paidIn(year.plusYears(1).atMonth(Month.JANUARY));
    }

    private static Map<PersonId, WorkersBenefitAdvancesPaid> totalAdvances(HouseholdState state, Year year) {
        var total = new LinkedHashMap<PersonId, WorkersBenefitAdvancesPaid>();
        state.plan
                .timeline()
                .people()
                .forEach(person -> total.put(
                        person.getId(),
                        WorkersBenefitAdvanceSchedule.advances(
                                        state.baseYearIncomes,
                                        person.getId(),
                                        year,
                                        state.plan.events().getDeath(person.getId()))
                                .paid()));
        return total;
    }

    /** Two reassessments' amounts by person, together. */
    private static Map<PersonId, Money> merged(Map<PersonId, Money> one, Map<PersonId, Money> other) {
        var merged = new LinkedHashMap<>(one);
        other.forEach((person, amount) -> merged.merge(person, amount, Money::plus));
        return merged;
    }

    /** What reworking a base year changes of the benefits paid on it. */
    @FunctionalInterface
    interface Redetermination {

        Redetermination NONE = (_, _) -> Map.of();

        Map<PersonId, BenefitOverpayments> owed(Year baseYear, Map<PersonId, AssessedIncome> before);
    }

    /**
     * Each person's reassessment paid with their next balance; one dead by {@code knownBy} whose estate left the
     * household has no balance with it, their estate pays it as it paid the final return's (ITA s. 159(1), (2)).
     *
     * @return by the deceased, what their estate outside the plan pays
     */
    static Map<PersonId, Money> payWithBalance(HouseholdState state, Reassessment more, Year knownBy) {
        var events = state.plan.events();
        var estatesLeft = new LinkedHashMap<PersonId, Money>();
        more.owed().forEach((person, amount) -> {
            if (events.findDeath(person)
                            .filter(death -> !Year.from(death).isAfter(knownBy))
                            .isPresent()
                    && events.estateLeavesHousehold(person)) {
                estatesLeft.merge(person, amount, Money::plus);
            } else {
                getRequired(state.people, person).owes(amount);
            }
        });
        return estatesLeft;
    }
}
