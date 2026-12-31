package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;

/**
 * What the year before's returns carry into a year, for every person ({@link CarryForwardBooks}): one value, so a
 * year's returns are kept by what they were worked from ({@link YearInputs}). Not the engine's
 * {@code personal.tax.CarriedForward}, what one year's returns leave as it worked it out (with what expired and the
 * T1As granted): this is the next year's side of it, a line for everyone, the gifts a year before left back apart.
 *
 * @param donations                 the household's, by the year they were made
 * @param ownGifts                  each person's own gifts, by the year made: only their return's
 * @param giftsLeftBack             each person's gifts of the year their final return carried back to the year before
 *                                  that the year before left unclaimed (a rework lowered what it may claim): the year of
 *                                  death's again
 * @param minimumTax                by the year it was paid
 * @param provincialTuition         the province's unused tuition credits, as an amount
 * @param netCapitalLosses          by loss year, each at its rate
 * @param pre1986CapitalLossBalance s. 111(8)
 * @param nonCapitalLosses          by loss year
 */
@Builder(toBuilder = true)
record CarriedIn(
        Map<Year, Money> donations,
        Map<PersonId, Map<Year, Money>> ownGifts,
        Map<PersonId, Money> giftsLeftBack,
        Map<PersonId, Map<Year, Money>> minimumTax,
        Map<PersonId, Money> tuition,
        Map<PersonId, Money> provincialTuition,
        Map<PersonId, Map<Year, Money>> netCapitalLosses,
        Map<PersonId, Money> pre1986CapitalLossBalance,
        Map<PersonId, Map<Year, Money>> nonCapitalLosses) {

    CarriedIn {
        donations = unmodifiableMap(new LinkedHashMap<>(donations));
        ownGifts = unmodifiableMap(new LinkedHashMap<>(ownGifts));
        giftsLeftBack = Map.copyOf(giftsLeftBack);
        minimumTax = unmodifiableMap(new LinkedHashMap<>(minimumTax));
        tuition = unmodifiableMap(new LinkedHashMap<>(tuition));
        provincialTuition = unmodifiableMap(new LinkedHashMap<>(provincialTuition));
        netCapitalLosses = unmodifiableMap(new LinkedHashMap<>(netCapitalLosses));
        pre1986CapitalLossBalance = unmodifiableMap(new LinkedHashMap<>(pre1986CapitalLossBalance));
        nonCapitalLosses = unmodifiableMap(new LinkedHashMap<>(nonCapitalLosses));
    }

    Map<Year, Money> ownGifts(PersonId personId) {
        return getRequired(ownGifts, personId);
    }

    Map<Year, Money> minimumTax(PersonId personId) {
        return getRequired(minimumTax, personId);
    }

    Money tuition(PersonId personId) {
        return getRequired(tuition, personId);
    }

    Money provincialTuition(PersonId personId) {
        return getRequired(provincialTuition, personId);
    }

    Map<Year, Money> netCapitalLosses(PersonId personId) {
        return getRequired(netCapitalLosses, personId);
    }

    Money pre1986CapitalLossBalance(PersonId personId) {
        return getRequired(pre1986CapitalLossBalance, personId);
    }

    Map<Year, Money> nonCapitalLosses(PersonId personId) {
        return getRequired(nonCapitalLosses, personId);
    }
}
