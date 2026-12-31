package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.planning.funding.FundingContext;
import com.jagsits.financial.planning.household.projector.YearStep.YearContext;
import com.jagsits.financial.planning.person.Taxpayer;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class IncomeSoFar {

    private final YearContext context;
    private final BookedFlows booked;

    /** Actual amounts; interest isn't counted. */
    Money of(Taxpayer person) {
        var income = context.plannedIncome();
        return income.employment(person.getId())
                .plus(income.other(person.getId()))
                .plus(income.benefits(person.getId()))
                .plus(booked.taxableWithdrawn(person.getId()))
                .plus(booked.dividendsReceived(person.getId()))
                .plus(booked.receivedThroughTrusts(person.getId()));
    }

    /** Actual GIS-countable amounts (without OAS); interest, dividend gross-up and the employment exemption aren't counted. */
    Money gisOf(Taxpayer person) {
        return of(person).minus(context.plannedIncome().oas(person.getId()));
    }

    FundingContext committed(YearSources sources) {
        return personId -> of(context.timeline().getPerson(personId)).plus(sources.minimumsTaxableTo(personId));
    }
}
