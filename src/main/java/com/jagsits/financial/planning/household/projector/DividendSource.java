package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.DividendRun;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.funding.Offer;
import com.jagsits.financial.planning.household.funding.CorporateSource;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
final class DividendSource implements HouseholdSource {

    private final CorporateSource source;
    private final FundingTiers dividends;
    private final AccountMoves books;
    private final Function<PersonId, HouseholdLedger> cashAccountOf;
    /**
     * Empty: the corporation as a whole (fills, its dividend incomes).
     */
    private final @Nullable DividendRun run;

    CorporateSource corporation() {
        return source;
    }

    @Override
    public FundingSourceId id() {
        return run == null ? source.corporationId() : run;
    }

    @Override
    public Offer offer(LocalDate date) {
        return offerFor(date, null);
    }

    @Override
    public Offer offer(LocalDate date, Money needed) {
        return offerFor(date, needed);
    }

    private Offer offerFor(LocalDate date, @Nullable Money needed) {
        Money remaining = dividends.remaining(source, date);
        if (!remaining.isPositive()) {
            return Offer.NONE;
        }
        Money recipientRoom = dividends.recipientRoom(source, date);
        Money maximum = dividends.payable(source, remaining, date);
        if (!recipientRoom.isPositive()) {
            return Offer.builder().maximum(maximum).fundable(Money.ZERO).build();
        }
        Money neededCash = needed == null
                ? null
                : needed.roundedTo(Money.CENT, RoundingMode.CEILING).min(recipientRoom);
        Money room = run == null ? remaining : remaining.min(dividends.runRoom(source, run.run(), date, neededCash));
        Money payable = room.equals(remaining) ? maximum : dividends.payable(source, room, date);
        if (neededCash != null && run != null && payable.isLessThan(neededCash) && room.isLessThan(remaining)) {
            Money exact = remaining.min(dividends.runRoom(source, run.run(), date, null));
            if (!exact.equals(room)) {
                payable = exact.equals(remaining) ? maximum : dividends.payable(source, exact, date);
            }
        }
        return Offer.builder()
                .maximum(maximum)
                .fundable(payable.min(recipientRoom))
                .build();
    }

    /** What a shortfall dividend can pay the recipients: the corporation's room for the whole declared, theirs. */
    Money shortfallLimit(LocalDate date) {
        return shortfallLimit(date, null);
    }

    private Money shortfallLimit(LocalDate date, @Nullable Money needed) {
        Money remaining = dividends.remaining(source, date);
        if (!remaining.isPositive()) {
            return Money.ZERO;
        }
        Money recipientRoom = dividends.recipientRoom(source, date);
        if (!recipientRoom.isPositive()) {
            return Money.ZERO;
        }
        Money neededCash = needed == null
                ? null
                : needed.roundedTo(Money.CENT, RoundingMode.CEILING).min(recipientRoom);
        Money room = run == null ? remaining : remaining.min(dividends.runRoom(source, run.run(), date, neededCash));
        Money payable = dividends.payable(source, room, date);
        if (neededCash != null && run != null && payable.isLessThan(neededCash) && room.isLessThan(remaining)) {
            Money exact = remaining.min(dividends.runRoom(source, run.run(), date, null));
            if (!exact.equals(room)) {
                payable = dividends.payable(source, exact, date);
            }
        }
        return payable.min(recipientRoom);
    }

    @Override
    public Taken withdraw(Money net, Money grossLimit, LocalDate date, FlowOrigin origin) {
        Money cap = net.min(grossLimit).atLeastZero();
        if (!cap.isPositive()) {
            return Taken.of(Money.ZERO, Money.ZERO);
        }
        Money limit = shortfallLimit(date, cap.roundedTo(Money.CENT, RoundingMode.CEILING));
        Money asked = cap.min(limit).atLeastZero();
        // Sized to cover the need, it's declared at least at it: rounded up to the cent, within the room (its whole
        // cents: a dividend is declared at the cent).
        Money take =
                asked.roundedTo(Money.CENT, RoundingMode.CEILING).min(limit.roundedTo(Money.CENT, RoundingMode.FLOOR));
        var paid = dividends.assign(source, take, date);
        // Paid to a short payment on the funding policy's behalf: through the cash-flow account, as a draw on an
        // account; what the trusts paid on came in as their payouts (booked by the ledger).
        Money paidOn = dividends.paidOnBooked();
        // What was paid, the trusts' payouts in it: at least what was asked where the rooms let it, a cent or so past
        // it where their payouts step so (drawsReaching), the surplus kept in the cash-flow account; what of the need
        // it met is taken, at the cent as declared.
        Money paidAll = Money.sum(paid.values());
        Money met = paidAll.min(take);
        if (origin == FlowOrigin.STRATEGY) {
            books.passThrough(paidAll, paidOn, met, date, Funders.byAmounts(paid));
        }
        creditDependants(date);
        return Taken.of(met, met);
    }

    @Override
    public boolean canFill(PersonId personId, LocalDate date) {
        return source.tosiFree().isFree(personId, date);
    }

    @Override
    public Money fillMaximum(PersonId personId, Money most, LocalDate date) {
        // The offer's most is what a shortfall shared among the recipients could take; one person's is their part.
        Money room = source.classes().any()
                ? dividends.roomFor(source, personId, dividends.remaining(source, date), date)
                : most;
        Money own = dividends
                .limitRoom(source.corporationId(), personId, date)
                .map(room::min)
                .orElse(room);
        // Its class's other taxpayer holders are paid with it, none past their own room.
        Money fits =
                dividends.coHoldersRoom(source, personId, date).map(own::min).orElse(own);
        // Nor anyone past theirs by what a trust holding some of the class makes theirs of it (s. 74.3, s. 56(4.1)).
        return dividends.topUpWithinTheRooms(source, personId, fits, date);
    }

    @Override
    public Money topUpRoom(PersonId personId, int run, Money most, LocalDate date) {
        return most.min(dividends.roomFor(source, personId, dividends.topUpRoom(source, personId, run, date), date));
    }

    @Override
    public Money fill(PersonId personId, Money gross, LocalDate date) {
        // The class's other taxpayer holders receive their part with it, into the cash-flow account.
        var paid = dividends.fill(source, personId, gross, date);
        paid.forEach((holder, part) -> {
            if (!holder.equals(personId)) {
                books.deposit(
                        books.cashFlowAccount(),
                        part,
                        date,
                        HouseholdFlow.Reason.FILL,
                        FlowOrigin.STRATEGY,
                        Funders.by(holder));
            }
        });
        // What the trusts pay on of their parts came in as their payouts (booked by the ledger): their money.
        var paidOn = dividends.topUpPaidOn();
        Money cash = Money.sum(paidOn.values());
        if (!cash.isZero()) {
            books.credit(books.cashFlowAccount(), cash, date, Funders.byAmounts(paidOn));
        }
        creditDependants(date);
        // What the person was paid, at the cent as the ledger paid it.
        return paid.getOrDefault(personId, Money.ZERO);
    }

    private void creditDependants(LocalDate date) {
        var toDependants = dividends.dependantCashBooked();
        if (toDependants.isEmpty()) {
            return;
        }
        toDependants.forEach((dependantId, cash) -> {
            var target = cashAccountOf.apply(dependantId);
            var by = dependantId.equals(target.account().getOwnerId())
                    ? Funders.by(dependantId)
                    : Funders.byShares(target.account().holderShares());
            books.credit(target, cash, date, by);
        });
    }
}
