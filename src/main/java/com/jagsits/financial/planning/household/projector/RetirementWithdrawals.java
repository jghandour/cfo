package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.personal.registered.WithdrawalLimitsCalculator;
import com.jagsits.financial.personal.registered.WithdrawalLimitsRequest;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.household.projector.YearStep.YearContext;
import com.jagsits.financial.planning.person.Person;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Period;
import java.time.Year;
import lombok.RequiredArgsConstructor;

/**
 * RRIF and LIF limits from the calculator, set when the year opens, on the January 1 balance (before a small balance
 * unlocks, after the other unlockings, which are taxable withdrawals); on December 31 the minimum is topped up, and a
 * LIF that withdraws its maximum takes the rest of it.
 */
@RequiredArgsConstructor
final class RetirementWithdrawals {

    private final WithdrawalLimitsCalculator calculator;

    void openYear(YearContext context, YearBooks books, LocalDate january1) {
        var stages = context.stages();
        for (var ledger : books.ledgers()) {
            var account = ledger.account();
            if (!account.isRetirementIncomeFund(ledger.stage())) {
                continue;
            }
            var taxpayer = context.timeline().findPerson(account.getOwnerId());
            Person owner = taxpayer.<Person>map(t -> t)
                    .or(() -> books.room().findPerson(account.getOwnerId()))
                    .orElseThrow();
            LocalDate minimumBirthDate =
                    taxpayer.map(t -> stages.minimumBirthDate(account, t)).orElseGet(owner::getBirthDate);
            // A fund is entered into on a December 31 (AccountConversions), so a year it's one in is never its first.
            // The minimum is on its value at the beginning of the year (s. 146.3(1) "minimum amount").
            Money balance = ledger.opening();
            WithdrawalLimitsRequest.WithdrawalLimitsRequestBuilder<?, ?> builder = account.lockedIn()
                    ? WithdrawalLimitsRequest.Lif.builder()
                            .ageAtYearEnd(owner.ageOn(january1.withMonth(12).withDayOfMonth(31)))
                            .jurisdiction(account.getLockedInJurisdiction())
                            .fund(account.findLockedInFund().orElse(null))
                            .yearEstablished(context.events()
                                    .findConversion(account.getId())
                                    .map(Year::from)
                                    .orElse(null))
                            .lastYearEarnings(ledger.lastGrowth())
                    : WithdrawalLimitsRequest.Rrif.builder();
            var request = builder.year(context.year())
                    .age(owner.ageOn(january1))
                    .spouseAge(
                            minimumBirthDate.equals(owner.getBirthDate())
                                    ? null
                                    : Period.between(minimumBirthDate, january1).getYears())
                    .balance(balance)
                    .qualifyingFund(stages.isQualifyingFund(account.getId()))
                    .build();
            var limits = calculator.calculate(request);
            ledger.setMinimum(limits.minimum().amount());
            limits.findMaximumWithdrawal().ifPresent(ledger::setMaximum);
            limits.findMaximumValueShare().ifPresent(ledger::setMaximumShare);
            ledger.limitedBy(limits.engine().tablesUsed());
            books.booked().read(limits.engine().tablesUsed());
        }
    }

    void yearEnd(YearBooks books, LocalDate date) {
        for (var ledger : books.ledgers()) {
            Money left = books.source(ledger.account().getId()).offer(date).minimum();
            if (left.isPositive()) {
                // Paid at the cent, rounded up so the year's withdrawals meet the minimum, within the balance.
                Money minimum = left.roundedTo(Money.CENT, RoundingMode.CEILING)
                        .min(ledger.balance().atLeastZero());
                var by = ledger.fundedBy();
                books.withdraw(ledger, minimum, date, HouseholdFlow.Reason.RRIF_MINIMUM, FlowOrigin.MANDATORY);
                books.deposit(
                        books.cashFlowAccount(),
                        minimum,
                        date,
                        HouseholdFlow.Reason.RRIF_MINIMUM,
                        FlowOrigin.MANDATORY,
                        by);
            }
        }
    }
}
