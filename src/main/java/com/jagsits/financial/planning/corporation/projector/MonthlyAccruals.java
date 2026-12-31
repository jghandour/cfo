package com.jagsits.financial.planning.corporation.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.planning.business.BusinessAccruals;
import com.jagsits.financial.planning.business.HstMethod;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Builder;

/**
 * Its business's months (BusinessAccruals.months) and scheduled running costs (BusinessAccruals.scheduledCosts) as its
 * flows: its business income, the HST kept, and its running costs.
 */
final class MonthlyAccruals {

    private MonthlyAccruals() {}

    @Builder(toBuilder = true)
    record Inputs(
            Corporation corporation,
            LocalDate closes,
            TaxYear taxYear,
            Timeline timeline,
            Market market,
            Money businessIncome,
            HstMethod.Kept hst) {
        Inputs {
            requireNonNull(corporation);
            requireNonNull(closes);
            requireNonNull(taxYear);
            requireNonNull(timeline);
            requireNonNull(market);
            requireNonNull(businessIncome);
            requireNonNull(hst);
        }
    }

    static List<CorporateFlow> of(Inputs inputs) {
        var corporation = inputs.corporation();
        var closes = inputs.closes();
        var taxYear = inputs.taxYear();
        var timeline = inputs.timeline();
        var market = inputs.market();
        var hst = inputs.hst();
        var id = corporation.getId();
        var flows = new ArrayList<CorporateFlow>();
        for (var month : BusinessAccruals.months(BusinessAccruals.MonthsInputs.builder()
                .owner(corporation)
                .closes(closes)
                .taxYear(taxYear)
                .timeline(timeline)
                .market(market)
                .yearIncome(inputs.businessIncome())
                .hst(hst)
                .build())) {
            CorporateFlow.addIfAny(
                    flows,
                    CorporateFlow.BusinessIncome.builder()
                            .date(month.end())
                            .amount(month.income())
                            .corporationId(id)
                            .build());
            CorporateFlow.addIfAny(
                    flows,
                    CorporateFlow.HstKept.builder()
                            .date(month.end())
                            .amount(month.hstKept())
                            .corporationId(id)
                            .tables(hst.tables())
                            .build());
            for (var cost : month.costs()) {
                CorporateFlow.addIfAny(
                        flows,
                        CorporateFlow.RunningCost.builder()
                                .date(month.end())
                                .amount(cost.amount())
                                .corporationId(id)
                                .character(cost.character())
                                .build());
            }
        }
        for (var cost : BusinessAccruals.scheduledCosts(corporation, closes, taxYear, timeline, market)) {
            CorporateFlow.addIfAny(
                    flows,
                    CorporateFlow.RunningCost.builder()
                            .date(cost.date())
                            .amount(cost.amount())
                            .corporationId(id)
                            .character(cost.character())
                            .convention(cost.convention())
                            .build());
        }
        return flows;
    }
}
