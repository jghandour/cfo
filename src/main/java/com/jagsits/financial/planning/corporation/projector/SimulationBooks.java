package com.jagsits.financial.planning.corporation.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyRules;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.corporate.tax.CorporateTaxRules;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.RequestCache;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.trust.TrustPayoutsToCorporations;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * What the parts of a simulation share, fixed as it starts: the plan's facts, each corporation's state, the run's books
 * and the calculators' caches. Each part keeps what it reads of them and its own state beside.
 *
 * @param order the corporations, payers first
 * @param associations the plan's, valued by the years the simulation files
 * @param states each corporation's state, the simulation's own map (kept, not copied)
 * @param taxCache the corporate tax calculator's answers for the projection: its year's rounds (each corporation's tax
 *     settled, its superficial losses reworked) ask again of a year that came out the same, and so does the
 *     projection's next run
 * @param instalmentsCache the rules' instalments for the projection: each run opens every corporation-year again
 * @param elections what the plan's last run found, which this one starts from
 * @param trustPayouts what the plan's trusts pay the corporations of the dividends they receive
 */
@Builder(toBuilder = true)
record SimulationBooks(
        List<Corporation> corporations,
        List<Corporation> order,
        Market market,
        LawChanges lawChanges,
        Timeline timeline,
        LifeEvents events,
        OwnershipGraph graph,
        Associations associations,
        Shareholders shareholders,
        FundingDividendPools dividendPools,

        @SharedMutable("the simulation's live map of each corporation's state, populated after construction")
        Map<CorporationId, CorporationState> states,

        RequestCache<CorporateTaxRequest, CorporateTaxResponse> taxCache,
        RequestCache<CorporateTaxPayments.InstalmentsAsked, CorporateTaxRules.Instalments> instalmentsCache,
        TradeRecord trades,
        CorporateReworks reworks,
        LastRunPools elections,
        CorporatePayrolls payrolls,
        InterCorporateLoanBook loanBook,
        TrustPayoutsToCorporations trustPayouts,
        CorporateTaxRules rules,
        CapitalPropertyRules capitalPropertyRules,
        CorporateHst hst) {

    SimulationBooks {
        corporations = List.copyOf(corporations);
        order = List.copyOf(order);
        requireNonNull(market);
        requireNonNull(lawChanges);
        requireNonNull(timeline);
        requireNonNull(events);
        requireNonNull(graph);
        requireNonNull(associations);
        requireNonNull(shareholders);
        requireNonNull(dividendPools);
        requireNonNull(states);
        requireNonNull(taxCache);
        requireNonNull(instalmentsCache);
        requireNonNull(trades);
        requireNonNull(reworks);
        requireNonNull(elections);
        requireNonNull(payrolls);
        requireNonNull(loanBook);
        requireNonNull(trustPayouts);
        requireNonNull(rules);
        requireNonNull(capitalPropertyRules);
        requireNonNull(hst);
    }
}
