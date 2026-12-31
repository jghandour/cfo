package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.corporate.tax.DividendOnShares;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.IssuedShares;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;

/**
 * What s. 112(3.01)(a) asks of a dividend a corporation pays a corporate holder, as the plan has it on the day: who
 * holds the payer's shares then (Shareholders, a trust's rollout's beneficiaries among them), and the persons the holder
 * doesn't deal with at arm's length then (Associations.notAtArmsLengthPersonsOn). The calculator decides from them; the
 * day's shares are one object for every dividend paid that day.
 */
@RequiredArgsConstructor
final class DividendFacts {

    private final Corporation payer;
    private final Associations associations;
    private final Shareholders shareholders;
    private final Map<LocalDate, Shareholdings> sharesOn = new ConcurrentHashMap<>();
    private final Map<CorporationId, Map<LocalDate, List<PartyId>>> personsOn = new ConcurrentHashMap<>();

    /** The dividend of {@code amount} the holder receives on {@code day}, with the day's facts. */
    DividendOnShares dividend(CorporationId holder, LocalDate day, Money amount) {
        return DividendOnShares.builder()
                .date(day)
                .amount(amount)
                .payerShareholdings(
                        sharesOn.computeIfAbsent(day, d -> IssuedShares.of(payer.getId(), shareholders.on(payer, d))))
                .notAtArmsLengthPersons(personsOn
                        .computeIfAbsent(holder, _ -> new ConcurrentHashMap<>())
                        .computeIfAbsent(day, d -> associations.notAtArmsLengthPersonsOn(holder, d)))
                .build();
    }
}
