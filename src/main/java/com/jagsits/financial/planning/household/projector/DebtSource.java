package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.debt.Debt;
import com.jagsits.financial.planning.debt.RevolvingFacility;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.funding.Offer;
import java.time.LocalDate;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A revolving household credit facility (LOC, PLOC, or HELOC) exposed to {@link com.jagsits.financial.planning.funding.FundingChain}
 * as a tax-free, zero-withholding funding source up to its live credit limit / LTV capacity.
 */
@RequiredArgsConstructor
final class DebtSource implements HouseholdSource {

    private final Debt debt;
    private final RevolvingFacility facility;
    private final Function<LocalDate, @Nullable Money> collateralValue;
    private final Function<LocalDate, Money> otherPropertyDebt;
    private final AccountMoves books;

    @Override
    public FundingSourceId id() {
        return debt.getId();
    }

    @Override
    public Offer offer(LocalDate date) {
        Money available = facility.availableCredit(date, collateralValue.apply(date), otherPropertyDebt.apply(date));
        return Offer.builder().maximum(available).fundable(available).build();
    }

    @Override
    public Taken withdraw(Money net, Money grossLimit, LocalDate date, FlowOrigin origin) {
        Money requested = net.atLeastZero().min(grossLimit.atLeastZero());
        Money taken = facility.draw(date, requested, collateralValue.apply(date), otherPropertyDebt.apply(date));
        if (taken.isPositive()) {
            books.booked()
                    .book(HouseholdFlow.DebtDraw.builder()
                            .date(date)
                            .amount(taken)
                            .debtId(debt.getId())
                            .origin(origin)
                            .build());
            if (origin == FlowOrigin.STRATEGY) {
                books.passThrough(taken, date, Funders.by(debt.getOwnerId()));
            }
        }
        return Taken.of(taken, taken);
    }

    @Override
    public boolean canFill(PersonId personId, LocalDate date) {
        return false;
    }

    @Override
    public Money fill(PersonId personId, Money gross, LocalDate date) {
        throw new IllegalStateException("Borrowing doesn't fill a tax bracket");
    }
}
