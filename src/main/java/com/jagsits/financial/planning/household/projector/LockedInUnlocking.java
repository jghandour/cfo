package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator;
import com.jagsits.financial.personal.registered.WithdrawalLimitsRequest;
import com.jagsits.financial.planning.account.AccountStage;
import com.jagsits.financial.planning.common.Growth;
import com.jagsits.financial.planning.event.Span;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.household.funding.LifConversion;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
final class LockedInUnlocking implements YearStep {

    private final WithdrawalLimitsCalculator calculator;

    @Override
    public void run(YearContext context, YearBooks books, LocalDate date) {
        unlockOnShortenedLifeExpectancy(context, books, date);
        unlockOnNonResidency(context, books, date);
    }

    /**
     * From the year the owner's shortened life expectancy is stated, each January 1 the plan's withdrawal (all of the
     * account when it gives none) is taken as taxable cash (the pension law allows a withdrawal, not a transfer).
     */
    private void unlockOnShortenedLifeExpectancy(YearContext context, YearBooks books, LocalDate date) {
        for (var ledger : books.ledgers()) {
            var account = ledger.account();
            var lockedIn = account.findLockedInJurisdiction();
            var from = context.stages()
                    .lifConversion(account.getId())
                    .flatMap(LifConversion::findShortenedLifeExpectancyFrom);
            if (lockedIn.isEmpty()
                    || from.isEmpty()
                    || !Span.builder().starts(from.get()).build().covers(context.year(), context.events())) {
                continue;
            }
            var answer = ask(
                    context,
                    ledger,
                    lockedIn.get(),
                    date,
                    UnlockingTrigger.builder().physicianStates(true).build());
            if (!answer.unlocking().shortenedLifeExpectancy()) {
                continue;
            }
            ledger.limitedBy(answer.tables());
            withdraw(
                    books,
                    ledger,
                    date,
                    HouseholdFlow.Reason.SHORTENED_LIFE_EXPECTANCY,
                    context.stages()
                            .lifConversion(account.getId())
                            .flatMap(LifConversion::findShortenedLifeExpectancyWithdrawal)
                            .map(amount -> inLaterDollars(context, amount))
                            .orElse(null));
        }
    }

    /**
     * Once the owner, out of Canada (a CEASED_TO_RESIDE period abroad covering the day), left it long enough before
     * (the jurisdiction's rules), each January 1 the plan's withdrawal (all of the account when it gives none) is taken
     * as taxable cash.
     */
    private void unlockOnNonResidency(YearContext context, YearBooks books, LocalDate date) {
        for (var ledger : books.ledgers()) {
            var account = ledger.account();
            var lockedIn = account.findLockedInJurisdiction();
            var conversion = context.stages().lifConversion(account.getId());
            if (lockedIn.isEmpty()
                    || conversion.isEmpty()
                    || !conversion.get().unlockOnNonResidency()
                    || ledger.balance().isZero()) {
                continue;
            }
            var jurisdiction = lockedIn.get();
            var departure = ResidenceInCanada.of(context.timeline().getPerson(account.getOwnerId()))
                    .ceasedOnOrBefore(date)
                    .orElse(null);
            // The time away decides it, whether or not it unlocks.
            var answer = ask(
                    context,
                    ledger,
                    jurisdiction,
                    date,
                    UnlockingTrigger.builder().departure(departure).build());
            books.booked().read(answer.tables());
            if (!answer.unlocking().nonResident()
                    || !Span.builder()
                            .starts(conversion.get().nonResidencyFrom())
                            .build()
                            .covers(context.year(), context.events())) {
                continue;
            }
            ledger.limitedBy(answer.tables());
            withdraw(
                    books,
                    ledger,
                    date,
                    HouseholdFlow.Reason.NON_RESIDENCY,
                    conversion
                            .get()
                            .findNonResidencyWithdrawal()
                            .map(amount -> inLaterDollars(context, amount))
                            .orElse(null));
        }
    }

    private static Money inLaterDollars(YearContext context, Money amount) {
        return Growth.inflation().grow(amount, context.year(), context.market());
    }

    private static void withdrawAll(
            YearBooks books, HouseholdLedger ledger, LocalDate date, HouseholdFlow.Reason reason) {
        withdraw(books, ledger, date, reason, null);
    }

    private static void withdraw(
            YearBooks books,
            HouseholdLedger ledger,
            LocalDate date,
            HouseholdFlow.Reason reason,
            @Nullable Money part) {
        Money balance = ledger.balance().atLeastZero();
        if (part != null) {
            balance = balance.min(part);
        }
        if (balance.isZero()) {
            return;
        }
        books.deposit(
                books.cashFlowAccount(),
                books.withdrawTaxable(ledger, balance, date, reason, FlowOrigin.STRATEGY),
                date,
                reason,
                FlowOrigin.STRATEGY,
                Funders.by(ledger.ownerId()));
    }

    /**
     * A LIRA becoming a LIF on December 31 may move part of its balance then (at most the jurisdiction's one-time
     * limit) to the owner's RRSP/RRIF, tax-free: it isn't a taxable withdrawal or an RRSP contribution.
     */
    void unlockAtConversion(YearContext context, YearBooks books, LocalDate date) {
        var stages = context.stages();
        for (var ledger : books.ledgers()) {
            var account = ledger.account();
            var conversion = stages.lifConversion(account.getId());
            var jurisdiction = account.findLockedInJurisdiction();
            var unlockTo = conversion.flatMap(LifConversion::findUnlockTo);
            if (jurisdiction.isEmpty()
                    || ledger.stage() != AccountStage.CONVERTING
                    || conversion.isEmpty()
                    || unlockTo.isEmpty()) {
                continue;
            }
            var answer = ask(
                    context,
                    ledger,
                    jurisdiction.get(),
                    date,
                    UnlockingTrigger.builder().transferredInDate(date).build());
            ledger.limitedBy(answer.tables());
            Rate fraction =
                    conversion.get().oneTimeUnlock().share(answer.unlocking().oneTimeUnlockShare());
            books.transferTaxFree(
                    ledger,
                    books.ledger(unlockTo.get()),
                    ledger.balance()
                            .atLeastZero()
                            .times(fraction)
                            .toMoney(Precision.CENTS, RoundingMode.DOWN)
                            .min(answer.unlocking().oneTimeUnlockMaximum()),
                    date,
                    HouseholdFlow.Reason.UNLOCKING,
                    FlowOrigin.STRATEGY);
        }
    }

    /**
     * Accounts whose rule allows it are emptied: moved tax-free to unlockTo where the law lets it go to an RRSP or
     * RRIF, else withdrawn as taxable cash to the cash-flow account. A LIF pays the year's minimum first: a RRIF's
     * property moves untaxed only with the minimum kept back for the annuitant (ITA s. 146.3(2)(e), (e.1)), or, into
     * an RRSP, deducted only above it (s. 60(l)(v)(D)).
     */
    void unlockSmallBalances(YearContext context, YearBooks books, LocalDate date) {
        Year year = context.year();
        for (var ledger : books.ledgers()) {
            var account = ledger.account();
            var conversion = context.stages().lifConversion(account.getId());
            var lockedIn = account.findLockedInJurisdiction();
            if (lockedIn.isEmpty() || conversion.isEmpty() || !conversion.get().unlockSmallBalance()) {
                continue;
            }
            var jurisdiction = lockedIn.get();
            Money balance = ledger.balance().atLeastZero();
            if (balance.isZero()) {
                continue;
            }
            // The minimum age and the threshold decide it, whether or not it unlocks.
            var answer = ask(
                    context,
                    ledger,
                    jurisdiction,
                    date,
                    UnlockingTrigger.builder()
                            .lockedInTotal(lockedInTotal(books, ledger, jurisdiction))
                            .build());
            books.booked().read(answer.tables());
            var smallBalance =
                    answer.unlocking().findSmallBalance().filter(WithdrawalLimitsCalculator.SmallBalance::eligible);
            if (smallBalance.isEmpty()
                    || !Span.builder()
                            .starts(conversion.get().smallBalanceFrom())
                            .build()
                            .covers(year, context.events())) {
                continue;
            }
            ledger.limitedBy(answer.tables());
            // Where the law only pays it to the owner, unlockTo is for the one-time unlocking alone.
            var named = conversion.get().findUnlockTo();
            var to = named.filter(_ -> smallBalance.get().transferAllowed());
            if (named.isPresent() && to.isEmpty()) {
                books.warnings().smallBalancePaidOut(account.getId(), named.get(), jurisdiction.getTitle(), balance);
            }
            if (to.isPresent()) {
                Money minimum = ledger.minimumLeft().min(balance);
                if (!minimum.isZero()) {
                    var by = ledger.fundedBy();
                    books.deposit(
                            books.cashFlowAccount(),
                            books.withdrawTaxable(
                                    ledger, minimum, date, HouseholdFlow.Reason.RRIF_MINIMUM, FlowOrigin.MANDATORY),
                            date,
                            HouseholdFlow.Reason.RRIF_MINIMUM,
                            FlowOrigin.MANDATORY,
                            by);
                }
                books.transferTaxFree(
                        ledger,
                        books.ledger(to.get()),
                        balance.minus(minimum),
                        date,
                        HouseholdFlow.Reason.SMALL_BALANCE,
                        FlowOrigin.STRATEGY);
            } else {
                withdrawAll(books, ledger, date, HouseholdFlow.Reason.SMALL_BALANCE);
            }
        }
    }

    @Builder
    private record Answer(WithdrawalLimitsCalculator.Unlocking unlocking, TablesUsed tables) {}

    @Builder(toBuilder = true)
    private record UnlockingTrigger(
            boolean physicianStates,
            @Nullable LocalDate departure,
            @Nullable Money lockedInTotal,
            @Nullable LocalDate transferredInDate) {}

    /**
     * The jurisdiction's unlocking rules for the account's owner on the day, from the calculator: the account held as
     * a LIF, which is the request's shape for any locked-in account.
     */
    private Answer ask(
            YearContext context,
            HouseholdLedger ledger,
            LockedInJurisdiction jurisdiction,
            LocalDate date,
            UnlockingTrigger trigger) {
        Year year = context.year();
        var owner = context.timeline().getPerson(ledger.ownerId());
        Money balance = ledger.balance().atLeastZero();
        var request = WithdrawalLimitsRequest.Lif.builder()
                .year(year)
                .age(owner.ageOn(year.atDay(1)))
                .ageAtYearEnd(owner.ageOn(year.atMonth(Month.DECEMBER).atEndOfMonth()))
                .jurisdiction(jurisdiction)
                .fund(ledger.account().findLockedInFund().orElse(null))
                .balance(balance)
                .unlocking(WithdrawalLimitsRequest.Unlocking.builder()
                        .birthDate(owner.getBirthDate())
                        .applicationDate(date)
                        .shortenedLifeExpectancyStated(trigger.physicianStates())
                        .departureFromCanada(trigger.departure())
                        .lockedInTotal(trigger.lockedInTotal())
                        .transferredInDate(trigger.transferredInDate())
                        // The fund is taken as established by the transfer on the day: its balance then is both.
                        .transferredIn(trigger.transferredInDate() == null ? null : balance)
                        .fundsInFund(trigger.transferredInDate() == null ? null : balance)
                        // The plan's one-time unlocking is one application, on the conversion's day.
                        .oneTimeUnlocked(Money.ZERO)
                        .wages(InflationIndexRequest.of(context.market().wages()))
                        .build())
                .build();
        var limits = (WithdrawalLimitsCalculator.LifLimits) calculator.calculate(request);
        var unlocking = limits.findUnlocking().orElseThrow();
        return Answer.builder()
                .unlocking(unlocking)
                .tables(unlocking.engine().tablesUsed())
                .build();
    }

    /** All of the owner's accounts under the jurisdiction's legislation. */
    private static Money lockedInTotal(YearBooks books, HouseholdLedger ledger, LockedInJurisdiction jurisdiction) {
        return books.ledgers().stream()
                .filter(l -> l.ownerId().equals(ledger.ownerId())
                        && l.account()
                                .findLockedInJurisdiction()
                                .filter(other -> other == jurisdiction)
                                .isPresent())
                .map(l -> l.balance().atLeastZero())
                .collect(Money.summing());
    }
}
