package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.household.funding.FundingClass;
import java.time.LocalDate;
import java.util.*;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Dividends the search tries on the corporation's classes on a day, as though declared too: draws on the day's
 * classes, or a top-up on one, each split among the class's holders as it would be paid (drawsTrial, topUpTrial).
 */
@Builder
record DividendTrial(
        CorporationId corporationId,
        LocalDate date,
        Map<FundingClass, Map<PartyId, Dividends>> draws,
        Map<FundingClass, Map<PersonId, Money>> cashDraws,
        @Nullable FundingClass topUpOn,
        Map<PartyId, Dividends> topUp) {

    DividendTrial {
        draws = Maps.copyOf(draws);
        cashDraws = Maps.copyOf(cashDraws);
        topUp = Maps.copyOf(topUp);
    }

    static DividendTrial topUp(
            CorporationId corporationId, LocalDate date, FundingClass c, Map<PartyId, Dividends> split) {
        return DividendTrial.builder()
                .corporationId(corporationId)
                .date(date)
                .draws(Map.of())
                .cashDraws(Map.of())
                .topUpOn(c)
                .topUp(split)
                .build();
    }

    Map<FundingClass, Map<PartyId, Dividends>> topUps() {
        return topUpOn == null ? Map.of() : Map.of(topUpOn, topUp);
    }

    /** What the draws add to each taxpayer holder's dividend income. */
    Map<PersonId, Money> paid() {
        var paid = new LinkedHashMap<PersonId, Money>();
        draws.forEach((c, split) -> TypedDividends.taxpayersPaid(c, split)
                .forEach((holder, part) -> paid.merge(holder, part, Money::plus)));
        return paid;
    }

    /** Total cash the draws pay to each taxpayer holder (dividends and returned paid-up capital). */
    Map<PersonId, Money> paidCash() {
        if (cashDraws.isEmpty()) {
            return paid();
        }
        var cash = new LinkedHashMap<PersonId, Money>();
        cashDraws
                .values()
                .forEach(byPerson -> byPerson.forEach((holder, amount) -> cash.merge(holder, amount, Money::plus)));
        return cash;
    }
}
