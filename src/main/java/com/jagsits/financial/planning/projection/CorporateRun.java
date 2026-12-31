package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.corporation.projector.WindUpLosses;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.funding.DividendReceived;
import com.jagsits.financial.planning.household.funding.CorporateSource;
import com.jagsits.financial.planning.household.funding.ShareholderLoan;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.projector.AccountPlan;
import com.jagsits.financial.planning.household.projector.AccountSimulation;
import com.jagsits.financial.planning.household.projector.AccountSimulation.AccountsYear;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.projection.trust.TrustPayouts;
import com.jagsits.financial.planning.shareholder.FreezeRedemptionTracker;
import com.jagsits.financial.planning.shareholder.InheritedShares;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * How a run's corporations run beside the household's: apart from it, their years run before the household's, or in
 * step with it, each year's dividend capacity from their state at the end of the year before and the year run with the
 * dividends the household took once its year is done.
 */
sealed interface CorporateRun {

    List<CorporationsYear> years();

    /** The household's plan funded from the corporations: their sources, loans and funding, where they fund it. */
    void fund(AccountPlan.AccountPlanBuilder plan);

    /** The household's run has started: what reads its draws as the corporations run is tied to it. */
    void householdStarted(AccountSimulation household);

    List<HouseholdFlow.Scheduled> startYear(Year year, RunSoFar soFar);

    /** What the year pays the trusts, as it starts. */
    List<CorporateFlow> dividendsToTrusts(Year year);

    AccountSimulation.YearEndRework endYear(Year year, AccountsYear accountsYear, AccountSimulation household);

    List<CorporationsYear> closed();

    WindUpLosses windUpLosses();

    /** CorporateSimulation.receivedOnSharesThroughDeaths, once the run is done. */
    List<DividendReceived> receivedOnSharesThroughDeaths(CorporationId corporationId);

    /** Opaque snapshot of the corporations' run at a calendar year end, for in-year replay restore. */
    interface Snapshot {}

    default @Nullable Snapshot snapshot() {
        return null;
    }

    default void restore(Snapshot snapshot) {
        throw new UnsupportedOperationException();
    }

    default @Nullable CorporationsYear lastYear() {
        var all = years();
        return all.isEmpty() ? null : all.getLast();
    }

    /** The corporations' whole run, before the household's. */
    @Builder(toBuilder = true)
    record Apart(
            List<CorporationsYear> years,
            WindUpLosses windUpLosses,
            Function<CorporationId, List<DividendReceived>> throughDeaths)
            implements CorporateRun {

        public Apart {
            years = List.copyOf(years);
            requireNonNull(windUpLosses);
            requireNonNull(throughDeaths);
        }

        @Override
        public void fund(AccountPlan.AccountPlanBuilder plan) {}

        @Override
        public void householdStarted(AccountSimulation household) {}

        @Override
        public List<DividendReceived> receivedOnSharesThroughDeaths(CorporationId corporationId) {
            return throughDeaths.apply(corporationId);
        }

        @Override
        public List<HouseholdFlow.Scheduled> startYear(Year year, RunSoFar soFar) {
            return List.of();
        }

        /** The corporations' years are run before the household's: what they paid. */
        @Override
        public List<CorporateFlow> dividendsToTrusts(Year year) {
            return TrustPayouts.booked(year, years);
        }

        @Override
        public AccountSimulation.YearEndRework endYear(
                Year year, AccountsYear accountsYear, AccountSimulation household) {
            return AccountSimulation.YearEndRework.NONE;
        }

        private static final Snapshot NONE = new Snapshot() {};

        @Override
        public @Nullable Snapshot snapshot() {
            return years.isEmpty() ? NONE : null;
        }

        @Override
        public void restore(Snapshot snapshot) {}

        @Override
        public List<CorporationsYear> closed() {
            return years;
        }
    }

    /** The corporations' run in step with the household's, through its funding. */
    @Builder(toBuilder = true)
    record InStep(
            LockstepFunding funding,
            List<CorporateSource> sources,
            List<ShareholderLoan> loans,
            YearRunner.RoundInputs round,
            LifeEvents events,
            Map<CorporationId, TosiFree> tosiFree,
            AccountId cashFlowAccountId,
            Map<PersonId, Dependant> dependants,
            Function<PersonId, AccountId> cashAccountOf,
            @Nullable FreezeRedemptionTracker freezeRedemptions)
            implements CorporateRun {

        public InStep {
            requireNonNull(funding);
            sources = List.copyOf(sources);
            loans = List.copyOf(loans);
            requireNonNull(round);
            requireNonNull(events);
            tosiFree = unmodifiableMap(new LinkedHashMap<>(tosiFree));
            requireNonNull(cashFlowAccountId);
            dependants = dependants == null ? Map.of() : Map.copyOf(dependants);
            requireNonNull(cashAccountOf);
        }

        @Override
        public List<CorporationsYear> years() {
            return funding.years();
        }

        @Override
        public void fund(AccountPlan.AccountPlanBuilder plan) {
            plan.corporations(sources).loans(loans).funding(funding);
        }

        @Override
        public void householdStarted(AccountSimulation household) {
            funding.drawnSoFar(household::drawnSoFar);
            funding.receivedIn(household::receivedIn);
            if (freezeRedemptions != null) {
                freezeRedemptions.netAssetsOnDay(funding::netAssetsOn);
                freezeRedemptions.receivedOnShares(funding::receivedOnShares);
            }
        }

        @Override
        public List<HouseholdFlow.Scheduled> startYear(Year year, RunSoFar soFar) {
            if (freezeRedemptions != null) {
                freezeRedemptions.startYear(year, soFar::attributions, onNoClass(year));
            }
            var decided = new ArrayList<>(
                    funding.startYear(year, round.dividendLimits().in(year, soFar)));
            decided.addAll(poolDividends(year));
            return decided;
        }

        /**
         * The year's dividends the plan schedules to persons on no class (their dividend incomes from a plan
         * corporation), as received: each counts against a redemption's loss on the frozen shares held that day (s.
         * 112(3)(a)).
         */
        private List<DividendReceived> onNoClass(Year year) {
            var received = new ArrayList<DividendReceived>();
            for (var flow : round.corporateFlows()) {
                if (flow instanceof CorporateFlow.Dividend d
                        && Year.from(d.date()).equals(year)
                        && d.recipientId() == null
                        && d.shareClassId() == null
                        && d.origin() != FlowOrigin.MANDATORY
                        && d.holderId() != null) {
                    d.holderId()
                            .findPerson()
                            .ifPresent(person -> received.add(DividendReceived.builder()
                                    .personId(person)
                                    .payerId(d.corporationId())
                                    .date(d.date())
                                    .dividends(Dividends.of(d.type(), d.amount()))
                                    .build()));
                }
            }
            return received;
        }

        /**
         * The year's class dividends out of pools to people: each to its holder while alive, after their death to
         * their heir once the shares are theirs (InheritedShares), else to no one; into the cash-flow account as a
         * dividend of its own type, its split income (TOSI) added to the year's. The corporations pay what's paid with
         * the year's flows.
         */
        private List<HouseholdFlow.Scheduled> poolDividends(Year year) {
            var tax = round.householdTax();
            var decided = new ArrayList<HouseholdFlow.Scheduled>();
            var paid = new ArrayList<CorporateFlow.Scheduled>();
            for (var d : funding.dividendsToPeople(year)) {
                var dependant = dependants.get(d.holderId());
                Optional<PersonId> recipient;
                if (dependant != null) {
                    recipient = dependant.ageIn(year) >= 0 && dependant.isAliveIn(year)
                            ? Optional.of(d.holderId())
                            : Optional.empty();
                } else {
                    LocalDate death = events.findDeath(d.holderId()).orElse(LocalDate.MAX);
                    recipient = !d.date().isAfter(death)
                            ? Optional.of(d.holderId())
                            : InheritedShares.heir(events, d.holderId())
                                    .filter(heir -> !d.date().isAfter(events.getDeath(heir)));
                }
                if (recipient.isEmpty()) {
                    continue;
                }
                var person = recipient.get();
                boolean isDependant = dependants.containsKey(person);
                decided.add(HouseholdFlow.Income.builder()
                        .date(d.date())
                        .amount(d.amount())
                        .toAccountId(isDependant ? cashAccountOf.apply(person) : cashFlowAccountId)
                        .personId(person)
                        .payerId(d.corporationId())
                        .gross(d.amount())
                        .withheld(Money.ZERO)
                        .deductions(TaxableAmounts.NONE)
                        .origin(FlowOrigin.SCHEDULED)
                        .character(TaxCharacter.of(d.type()))
                        .build());
                paid.add(CorporateFlow.Dividend.builder()
                        .date(d.date())
                        .amount(d.amount())
                        .corporationId(d.corporationId())
                        .type(d.type())
                        .holderId(person)
                        .elected(d.elected())
                        .origin(FlowOrigin.SCHEDULED)
                        .build());
                if (!isDependant && !getRequired(tosiFree, d.corporationId()).isFree(person, d.date())) {
                    tax.addSplit(year, person, SplitDividends.of(d.type(), d.amount()));
                }
            }
            funding.paidToPeople(paid);
            return decided;
        }

        /** The fixed class dividends to them, and those out of pools as the corporations work them out. */
        @Override
        public List<CorporateFlow> dividendsToTrusts(Year year) {
            return Stream.<CorporateFlow>concat(
                            round.corporateFlows().stream()
                                    .filter(f -> Year.from(f.date()).equals(year)
                                            && f.findTrust().isPresent()),
                            funding.dividendsToTrusts(year).stream())
                    .toList();
        }

        @Override
        public AccountSimulation.YearEndRework endYear(
                Year year, AccountsYear accountsYear, AccountSimulation household) {
            if (freezeRedemptions != null) {
                freezeRedemptions.endYear(year);
            }
            var retyped = funding.yearEnded(
                    year,
                    accountsYear.corporateDividends(),
                    accountsYear.dividendsByDate(),
                    accountsYear.loanRepayments(),
                    accountsYear.capitalReturned(),
                    accountsYear.loansNotRepaid());
            // What the corporations' years paid taxable of the household's capital dividends, its returns reassessed,
            // the year before's first (a taxation year that began in it, closed in this one); their trades of the year
            // are in: the household's losses of it and the year before again.
            var byYear = RetypedByYear.of(year, retyped);
            AccountSimulation.YearEndRework rework;
            if (byYear.yearBefore().isEmpty()) {
                rework = household.retypeCapital(year, byYear.thisYear());
            } else {
                var yearBefore = household.retypeCapital(year.minusYears(1), byYear.yearBefore());
                rework = yearBefore.plus(household.retypeCapital(year, byYear.thisYear()));
            }
            if (freezeRedemptions != null && !retyped.isEmpty()) {
                // A retype settles the year's redemptions again (s. 112(3)(a)), what s. 40(3.6)(b) adds with them.
                freezeRedemptions.endYear(year);
            }
            return rework.plus(household.reworkSuperficialLosses(year.minusYears(1)))
                    .plus(household.reworkSuperficialLosses(year));
        }

        @Override
        public List<CorporationsYear> closed() {
            return funding.yearsAsTheyStandNow();
        }

        @Override
        public List<DividendReceived> receivedOnSharesThroughDeaths(CorporationId corporationId) {
            return funding.receivedOnSharesThroughDeaths(corporationId);
        }

        @Override
        public WindUpLosses windUpLosses() {
            return funding.windUpLosses();
        }

        @Override
        public @Nullable Snapshot snapshot() {
            return funding.snapshot();
        }

        @Override
        public void restore(Snapshot snapshot) {
            funding.restore((LockstepFunding.Snapshot) snapshot);
        }
    }
}
