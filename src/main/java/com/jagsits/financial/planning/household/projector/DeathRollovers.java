package com.jagsits.financial.planning.household.projector;

import static java.util.Collections.unmodifiableMap;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.household.projector.YearStep.YearContext;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;

/**
 * An owner who dies this year (at its end) leaves their RRSPs, RRIFs, LIRAs and LIFs, booked as the property at death
 * calculator disposes of them (RegisteredPlansAtDeath): what the surviving spouse may transfer moved tax-free into the
 * spouse's RRSP; the rest paid to the cash-flow account, the spouse's income where it was paid to them (a refund of
 * premiums or designated benefit), else the owner's on the final return. Each is the calculator's figure, at the cent
 * as the slip reports it, within what the plan still holds, so the plan is paid out to nil, never overdrawn.
 */
final class DeathRollovers {

    private final RegisteredPlansAtDeath registered = new RegisteredPlansAtDeath();

    /**
     * @param noRollover accountId → the surviving spouse who had no RRSP to receive its rollover (taxed instead)
     * @param toDeceased personId → what their plans paid into the cash-flow account as the owner's, the estate's
     */
    @Builder(toBuilder = true)
    record Paid(Map<AccountId, PersonId> noRollover, Map<PersonId, Money> toDeceased) {

        Paid {
            noRollover = unmodifiableMap(new LinkedHashMap<>(noRollover));
            toDeceased = unmodifiableMap(new LinkedHashMap<>(toDeceased));
        }
    }

    Paid run(DeathDispositions dispositions, YearContext context, YearBooks books, LocalDate date) {
        var noRollover = new LinkedHashMap<AccountId, PersonId>();
        var toDeceased = new LinkedHashMap<PersonId, Money>();
        for (var plan : registered.dispose(dispositions, context, books)) {
            var ledger = plan.ledger();
            var paid = plan.paid();
            Money toBeneficiary = paid.refundOfPremiums().plus(paid.designatedBenefit());
            if (plan.findTransfer().isPresent()) {
                Money transferred = paid.transferable().min(held(ledger));
                if (!transferred.isZero()) {
                    books.transferTaxFree(
                            ledger,
                            plan.findTransfer().get(),
                            transferred,
                            date,
                            HouseholdFlow.Reason.ROLLOVER,
                            FlowOrigin.MANDATORY);
                }
                toBeneficiary = toBeneficiary.minus(transferred);
            }
            toBeneficiary = toBeneficiary.min(held(ledger));
            if (!toBeneficiary.isZero()) {
                PersonId beneficiary = plan.findSpouse().or(plan::findChild).orElseThrow();
                books.taxAtDeathToBeneficiary(
                        ledger,
                        toBeneficiary,
                        date,
                        beneficiary,
                        paid.designatedBenefit().isPositive());
                if (plan.findSpouse().isPresent()) {
                    noRollover.put(ledger.account().getId(), plan.findSpouse().get());
                }
            }
            Money toEstate = paid.toDeceased().min(held(ledger));
            books.taxAtDeath(ledger, toEstate, date);
            if (!toEstate.isZero()) {
                toDeceased.merge(ledger.ownerId(), toEstate, Money::plus);
            }
        }
        return Paid.builder().noRollover(noRollover).toDeceased(toDeceased).build();
    }

    private static Money held(HouseholdLedger ledger) {
        return ledger.balance().atLeastZero();
    }
}
