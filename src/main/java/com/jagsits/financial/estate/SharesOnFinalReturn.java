package com.jagsits.financial.estate;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import lombok.Builder;

/**
 * A deceased's shares on their final return: the gain at death (Schedule 3's shares line, s. 70(5)) and the part of the
 * estate's capital losses the legal representative elects the deceased's (s. 164(6)(c)), handed to personal tax apart,
 * so that no earlier year deducts the elected part (s. 164(6)(f)).
 *
 * @param gainAtDeath              the deceased's gain on the shares at death
 * @param capitalLossesTransferred the estate's capital losses elected the deceased's, in full
 */
@Builder
record SharesOnFinalReturn(Money gainAtDeath, Money capitalLossesTransferred) {

    SharesOnFinalReturn {
        requireNonNull(gainAtDeath);
        requireNonNull(capitalLossesTransferred);
    }

    /** A gain at death and the estate's losses elected the deceased's. */
    static SharesOnFinalReturn of(Money gainAtDeath, Money capitalLossesTransferred) {
        return builder()
                .gainAtDeath(gainAtDeath)
                .capitalLossesTransferred(capitalLossesTransferred)
                .build();
    }

    /** A gain with no loss of the estate transferred. */
    static SharesOnFinalReturn gain(Money gainAtDeath) {
        return of(gainAtDeath, Money.ZERO);
    }

    /** The shares the way an outcome takes them: its gain at death and the losses it transfers. */
    static SharesOnFinalReturn of(SharesAtDeath.Outcome outcome) {
        return of(outcome.capitalGain(), outcome.capitalLossesTransferred());
    }

    /** {@code person} with the gain added to their shares line and the elected losses to those transferred. */
    PersonalTaxRequest.Taxpayer filedOn(PersonalTaxRequest.Taxpayer person) {
        return person.withSharesGainOrLoss(person.getSharesGainOrLoss().plus(gainAtDeath))
                .withCapitalLossesTransferred(
                        person.getCapitalLossesTransferred().plus(capitalLossesTransferred));
    }
}
