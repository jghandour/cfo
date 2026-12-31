package com.jagsits.financial.planning.corporation.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.ReassessmentChange;
import lombok.Builder;

/**
 * Next year's opening from a year's return: the calculator's ({@link CorporateTax#nextOpening()}), with what only the
 * plan knows applied once each.
 */
final class NextOpening {
    private NextOpening() {}

    /**
     * @param reassessed what other years' returns, reassessed for the year's losses carried back (s. 111(1), 129(4)) and
     *     a payer's through its Part IV (s. 186(1)(b)), change of each RDTOH at its end, after their refunds: on lines
     *     530 and 545, this return's own refunds unchanged
     * @param closing it closes in the year: its balance is settled on the day, and it has no Part I or provincial tax to
     *     base instalments on (s. 157(1) asks none for a year it doesn't have)
     * @param carryBackRefund what the year's losses carried back give back (s. 152(6)(c)), off what it owes
     * @param payersTax what payers' losses carried back add to its returns (s. 186(1)(b)), owed with the balance
     * @param instalmentsOverpaid what its instalments paid past those its return requires, off the balance (s.
     *     157(1)(b)); none closing (settled at the close)
     */
    @Builder(toBuilder = true)
    record Changes(
            ReassessmentChange reassessed,
            boolean closing,
            Money carryBackRefund,
            Money payersTax,
            Money instalmentsOverpaid) {

        Changes {
            requireNonNull(reassessed);
            requireNonNull(carryBackRefund);
            requireNonNull(payersTax);
            requireNonNull(instalmentsOverpaid);
        }

        /** A return reworked: its other years' moves already in it (the rework's own opening change). */
        static Changes reworked(boolean closing) {
            return builder()
                    .reassessed(ReassessmentChange.NONE)
                    .closing(closing)
                    .carryBackRefund(Money.ZERO)
                    .payersTax(Money.ZERO)
                    .instalmentsOverpaid(Money.ZERO)
                    .build();
        }
    }

    static Opening of(CorporateTax filed, Changes changes) {
        var next = filed.nextOpening();
        Money balance = changes.closing() ? Money.ZERO : next.getTaxOwing();
        // Part III tax is paid at the time of each T2054 election in the year (ITA s. 184(2)), not carried into next
        // year's balance.
        var moved = PoolChanges.rdtohMoved(next.getNotional(), changes.reassessed());
        var opening = next.toBuilder()
                .notional(moved)
                .dividendRefundFromEligibleRdtoh(
                        next.getDividendRefundFromEligibleRdtoh().min(moved.eligibleRdtoh()))
                .dividendRefundFromNonEligibleRdtoh(
                        next.getDividendRefundFromNonEligibleRdtoh().min(moved.nonEligibleRdtoh()))
                .partIIITaxOwing(Money.ZERO)
                .taxOwing(balance.minus(changes.carryBackRefund())
                        .plus(changes.payersTax())
                        .minus(changes.instalmentsOverpaid()));
        if (changes.closing()) {
            opening.federalTax(Money.ZERO).provincialTax(Money.ZERO);
        }
        return opening.build();
    }
}
