package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.funding.Offer;
import com.jagsits.financial.planning.household.funding.ShareholderLoan;
import java.time.LocalDate;
import java.util.Collections;
import java.util.NavigableMap;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;

/**
 * Up to what it owed as its corporation's taxation year began and what the corporation can repay on its loans in that
 * year, shared with its other loans (LoanRoom: the household's year where the corporation's ends December 31). The
 * corporation pays it from its own cash on the date.
 */
@RequiredArgsConstructor
final class LoanSource implements HouseholdSource {

    private final ShareholderLoan loan;
    private final LoanRoom room;

    private final AccountMoves books;
    /**
     * What the funding order and a death's call asked of it that its corporation couldn't repay, by day: each day's is
     * what it adds to what the corporation's taxation year holding the day was already asked, in the household's year
     * before as well (negative where what it still owes has since fallen below that), so a taxation year's days add
     * up to what it couldn't repay in it, never more than it owes.
     */
    private final NavigableMap<LocalDate, Money> notRepaid = new TreeMap<>();

    @Override
    public FundingSourceId id() {
        return loan.loanAccountId();
    }

    AccountId loanAccountId() {
        return loan.loanAccountId();
    }

    /** What the corporation owed on it at the start of the year. */
    Money owed() {
        return room.owedAtYearStart();
    }

    private Money drawable(LocalDate date) {
        return room.owedLeft(date).min(room.repayableLeft(date)).atLeastZero();
    }

    @Override
    public Offer offer(LocalDate date) {
        Money drawable = drawable(date);
        return Offer.builder()
                .maximum(drawable)
                .fundable(drawable)
                .blocked(room.owedLeft(date).minus(drawable))
                .build();
    }

    @Override
    public void refused(Money amount, LocalDate date) {
        Money soFar = room.notRepaidBefore(date)
                .plus(Money.sum(notRepaid.tailMap(room.began(date), true).values()));
        Money now = soFar.plus(amount).min(room.owedLeft(date));
        if (!now.equals(soFar)) {
            notRepaid.merge(date, now.minus(soFar), Money::plus);
        }
    }

    NavigableMap<LocalDate, Money> notRepaid() {
        return Collections.unmodifiableNavigableMap(notRepaid);
    }

    /**
     * Called at the shareholder's death, on {@code date}: what it repays of what it still owes, at most upTo (its
     * SCHEDULED repayments this year aren't flows it books); what it can't repay is refused.
     */
    Money call(Money upTo, LocalDate date) {
        Money owing = room.owedLeft(date).min(upTo);
        Money repaid = owing.min(drawable(date));
        if (owing.minus(repaid).isPositive()) {
            refused(owing.minus(repaid), date);
        }
        return repaid;
    }

    @Override
    public Taken withdraw(Money net, Money grossLimit, LocalDate date, FlowOrigin origin) {
        Money take = drawable(date).min(grossLimit.atLeastZero()).min(net).atLeastZero();
        if (take.isPositive()) {
            books.booked()
                    .book(HouseholdFlow.LoanRepayment.builder()
                            .date(date)
                            .amount(take)
                            .payerId(loan.corporationId())
                            .loanAccountId(loan.loanAccountId())
                            .shareholderId(loan.shareholderId())
                            .origin(origin)
                            .build());
            if (origin == FlowOrigin.STRATEGY) {
                books.passThrough(take, date, Funders.by(loan.shareholderId()));
            }
        }
        return Taken.of(take, take);
    }

    /**
     * Not income: a fill tops up taxable income.
     */
    @Override
    public boolean canFill(PersonId personId, LocalDate date) {
        return false;
    }

    @Override
    public Money fill(PersonId personId, Money gross, LocalDate date) {
        throw new IllegalStateException("A shareholder loan doesn't fill a bracket");
    }
}
