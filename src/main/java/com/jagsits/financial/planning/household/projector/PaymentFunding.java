package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.funding.FundingChain;
import com.jagsits.financial.planning.funding.FundingContext;
import com.jagsits.financial.planning.funding.Offer;
import com.jagsits.financial.planning.household.projector.YearStep.YearContext;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.function.Consumer;

final class PaymentFunding {

    private final YearContext context;
    private final YearSources sources;
    private final IncomeCaps caps;
    private final FundingChain chain;

    PaymentFunding(YearContext context, YearSources sources, IncomeCaps caps, FundingContext fundingContext) {
        this.context = context;
        this.sources = sources;
        this.caps = caps;
        this.chain = new FundingChain(sources, context.policy().funding(), fundingContext, this::capTaxableDraws);
    }

    void pay(Money amount, HouseholdLedger source, LocalDate date, FlowOrigin origin) {
        chain.pay(amount, sources.source(source), date, origin);
    }

    Money payExcluding(
            Money amount, HouseholdLedger source, FundingSourceId excludedId, LocalDate date, FlowOrigin origin) {
        return chain.payExcluding(amount, sources.source(source), excludedId, date, origin);
    }

    interface Day {

        void pay(Money amount, HouseholdLedger source, FlowOrigin origin);

        /**
         * A transfer of what its target accepts: `received` takes what reaches the target as it's funded (the caller
         * puts it in the target).
         */
        void transfer(Money amount, HouseholdLedger source, HouseholdLedger target, Consumer<Money> received);
    }

    void day(LocalDate date, Consumer<Day> payments) {
        chain.day(
                date,
                funds -> payments.accept(new Day() {
                    @Override
                    public void pay(Money amount, HouseholdLedger source, FlowOrigin origin) {
                        funds.pay(amount, sources.source(source), origin);
                    }

                    @Override
                    public void transfer(
                            Money amount, HouseholdLedger source, HouseholdLedger target, Consumer<Money> received) {
                        if (amount.isPositive()) {
                            funds.transfer(amount, sources.source(source), sources.source(target), received);
                        }
                    }
                }));
    }

    Money shortfall() {
        return chain.shortfall();
    }

    void drawAhead(Money amount, LocalDate date) {
        chain.drawAhead(amount, date);
    }

    Map<AccountId, NavigableMap<LocalDate, Money>> loansNotRepaid() {
        return sources.loansNotRepaid();
    }

    /**
     * Limit − (employment, dividends, CPP and OAS this year + their RRSP/RRIF withdrawals so far). Interest and the
     * dividend gross-up aren't counted, so the cap is approximate.
     */
    private void capTaxableDraws(Map<FundingSourceId, Offer> offers) {
        for (var person : context.timeline().people()) {
            var cap = caps.findRoom(person);
            if (cap.isEmpty()) {
                continue;
            }
            Money room = cap.get();
            for (var entry : List.copyOf(offers.entrySet())) {
                var id = entry.getKey();
                var offer = entry.getValue();
                if (offer.findTaxableOwner().filter(person.getId()::equals).isEmpty()) {
                    continue;
                }
                Money allowed = offer.fundable().min(room);
                room = room.minus(allowed);
                if (allowed.isPositive()) {
                    offers.put(id, offer.withFundable(allowed));
                } else {
                    offers.remove(id);
                }
            }
        }
        var gisRoom = caps.findGisRoom(context.timeline().people());
        if (gisRoom.isPresent()) {
            Money room = gisRoom.get();
            for (var entry : List.copyOf(offers.entrySet())) {
                var id = entry.getKey();
                var offer = entry.getValue();
                if (offer.findTaxableOwner().isEmpty()) {
                    continue;
                }
                Money allowed = offer.fundable().min(room);
                room = room.minus(allowed);
                if (allowed.isPositive()) {
                    offers.put(id, offer.withFundable(allowed));
                } else {
                    offers.remove(id);
                }
            }
        }
    }
}
