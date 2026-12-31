package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.registered.WithholdingSchedule;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.funding.Offer;
import com.jagsits.financial.planning.funding.Withholding;
import com.jagsits.financial.planning.household.funding.ScheduledWithholding;
import com.jagsits.financial.planning.household.projector.YearStep.YearContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Optional;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
final class AccountSource implements HouseholdSource {

    private final HouseholdLedger ledger;
    private final YearContext context;
    private final AccountMoves books;
    private final WithholdingTax withholding;
    private final WithdrawalWithholding withheld;
    private final @Nullable Function<LocalDate, Money> drawableCap;
    /**
     * The day withdrawals were last made, what they took that day (gross), and the rest of the minimum when it began:
     * a day's withdrawals are one payment (Reg. 103(4); docs/model/personal-tax.md).
     */
    private @Nullable LocalDate day;

    private Money dayGross = Money.ZERO;
    private Money dayExempt = Money.ZERO;
    private Money dayWithheld = Money.ZERO;

    @Override
    public FundingSourceId id() {
        return ledger.account().getId();
    }

    Money drawable(LocalDate date) {
        Money balance = ledger.balance().atLeastZero();
        Money floor = floor();
        Money drawable = balance.min(ledger.maximumLeft());
        drawable = floor.isZero() ? drawable : drawable.minus(floor).atLeastZero();
        return drawableCap == null ? drawable : drawable.min(drawableCap.apply(date));
    }

    @Override
    public Offer offer(LocalDate date) {
        Money drawable = drawable(date);
        return Offer.builder()
                .open(canWithdraw(date))
                .maximum(drawable)
                .fundable(Offer.fundableOf(drawable))
                .minimum(minimum())
                .taxableOwner(taxableOwner().orElse(null))
                .withholding(
                        ledger.account().taxedOnWithdrawal()
                                ? ScheduledWithholding.builder()
                                        .schedule(withholding(date))
                                        .build()
                                : Withholding.NONE)
                .build();
    }

    /**
     * An RRSP's, RRIF's or LIF's on the date, for what a further withdrawal adds to the day's: nothing on the rest of
     * its minimum as the day began, then by the tiers on the day's total; none on other accounts.
     */
    WithholdingSchedule withholding(LocalDate date) {
        if (!ledger.account().taxedOnWithdrawal()) {
            return WithholdingSchedule.NONE;
        }
        boolean sameDay = date.equals(day);
        return withholding
                .of(ledger.ownerId(), date, sameDay ? dayExempt : minimum())
                .withTaken(sameDay ? dayGross : Money.ZERO);
    }

    private Money took(Money gross, LocalDate date) {
        if (!date.equals(day)) {
            day = date;
            dayExempt = minimum();
            dayGross = Money.ZERO;
            dayWithheld = Money.ZERO;
        }
        Money dayBooked = dayGross;
        dayGross = dayGross.plus(gross);
        if (!ledger.account().taxedOnWithdrawal()) {
            return Money.ZERO;
        }
        Money onDay = withheld.onDay(ledger, date, dayGross, dayBooked);
        Money tax = onDay.minus(dayWithheld);
        dayWithheld = onDay;
        return tax;
    }

    Money withdrawGross(Money gross, LocalDate date, HouseholdFlow.Reason reason, FlowOrigin origin) {
        Money tax = took(gross, date);
        books.withdraw(ledger, gross, tax, date, reason, origin);
        return gross.minus(tax);
    }

    /**
     * Withdraws `gross` as part of the day's payment, for the income it is (a fill): all of it unless re-rating the
     * day would make it deliver less than nothing, then to a tier where that delivers no less, or nothing.
     */
    private Money withdrawUpTo(Money gross, LocalDate date, HouseholdFlow.Reason reason, FlowOrigin origin) {
        var withdrawal = withholding(date).forGross(gross);
        if (!withdrawal.gross().isGreaterThan(Money.ZERO)) {
            return Money.ZERO;
        }
        Money tax = took(withdrawal.gross(), date);
        books.withdraw(ledger, withdrawal.gross(), tax, date, reason, origin);
        return withdrawal.gross().minus(tax);
    }

    Money netOf(Money gross, LocalDate date) {
        return withholding(date).forGross(gross).net();
    }

    Money payOut(Money gross, LocalDate date) {
        return withdrawUpTo(gross, date, HouseholdFlow.Reason.PAYMENT, FlowOrigin.SCHEDULED);
    }

    boolean isTaxableTo(PersonId personId) {
        return ledger.isTaxableTo(personId);
    }

    Money minimum() {
        return ledger.minimumLeft().min(ledger.balance().atLeastZero());
    }

    private Money floor() {
        // Kept in whole cents, as the balance is.
        return ledger.account()
                .minimumBalance()
                .times(context.inflationFactor())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * What its minimum balance holds: spent only when nothing else can pay. Only a cash account has one; a LIF's
     * maximum is a hard limit, not a reserve.
     */
    Money reserve() {
        return ledger.balance().atLeastZero().min(floor());
    }

    @Override
    public Money spendReserve(Money amount, LocalDate date, FlowOrigin origin) {
        Money take = reserve().min(amount);
        books.withdraw(ledger, take, date, HouseholdFlow.Reason.PAYMENT, origin);
        passThrough(take, date, origin);
        return take;
    }

    private boolean canWithdraw(LocalDate date) {
        var account = ledger.account();
        if (account.locksWithdrawals(ledger.stage())) {
            return false;
        }
        if (ledger.isHeld(date)) {
            return false;
        }
        return !account.lockedUntilRetirement()
                || !date.isBefore(context.events().getRetirement(account.getOwnerId()));
    }

    /**
     * RRSP/RRIF withdrawals above the year's RRIF minimum have tax withheld at source (a prepayment credited to the
     * owner), so more is taken to deliver the same net.
     */
    @Override
    public Taken withdraw(Money net, Money grossLimit, LocalDate date, FlowOrigin origin) {
        // What can be drawn, a limit: down to the cent.
        Money balance = drawable(date).min(grossLimit.atLeastZero()).roundedTo(Money.CENT, RoundingMode.FLOOR);
        if (!ledger.account().taxedOnWithdrawal()) {
            // The projection pays what it sizes at the cent: at least the net asked, within what can be drawn.
            Money take = net.roundedTo(Money.CENT, RoundingMode.CEILING).min(balance);
            books.withdraw(ledger, take, date, HouseholdFlow.Reason.PAYMENT, origin);
            passThrough(take, date, origin);
            return Taken.of(take, take);
        }
        // The gross the schedule finds, rounded up to the cent within what can be drawn: the withholding is the
        // schedule's on what's withdrawn.
        Money gross = withholding(date)
                .forNet(net, balance)
                .gross()
                .roundedTo(Money.CENT, RoundingMode.CEILING)
                .min(balance);
        Money tax = took(gross, date);
        Money delivered = gross.minus(tax);
        books.withdraw(ledger, gross, tax, date, HouseholdFlow.Reason.PAYMENT, origin);
        passThrough(delivered, date, origin);
        return Taken.of(gross, delivered);
    }

    /**
     * A draw on another payment's behalf (the funding policy's, a reserve not the payer's: STRATEGY; a payment's own
     * account and the cash-flow account pay with the payment's origin) passes through the cash-flow account.
     */
    private void passThrough(Money net, LocalDate date, FlowOrigin origin) {
        if (origin == FlowOrigin.STRATEGY && ledger != books.cashFlowAccount()) {
            books.passThrough(net, date, ledger.fundedBy());
        }
    }

    @Override
    public boolean canFill(PersonId personId, LocalDate date) {
        return true;
    }

    @Override
    public Money fill(PersonId personId, Money gross, LocalDate date) {
        return withdrawUpTo(gross, date, HouseholdFlow.Reason.FILL, FlowOrigin.STRATEGY);
    }

    private Optional<PersonId> taxableOwner() {
        return ledger.account()
                .findTaxableOwner()
                .filter(owner -> context.events().isAlive(owner, context.year()));
    }
}
