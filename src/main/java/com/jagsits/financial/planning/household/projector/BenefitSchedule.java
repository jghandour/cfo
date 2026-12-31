package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.benefit.oas.OasOneStartResponse;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.OasPension;
import com.jagsits.financial.planning.person.Taxpayer;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import lombok.Builder;

interface BenefitSchedule {

    List<HouseholdFlow.Scheduled> payments(Inputs inputs);

    /**
     * What a reassessment of the base year of the year's months makes each person owe on what the year paid (negative:
     * what it now owes them), the year's payments on {@code asPaid}'s income against {@code asAssessed}'s: none for a
     * benefit the base year's return doesn't redetermine.
     */
    default Map<PersonId, BenefitOverpayments> overpaid(Inputs asPaid, Inputs asAssessed) {
        return Map.of();
    }

    /**
     * What a benefit schedule reads of the year and the household.
     *
     * @param from the first date paid (the projection's start in its first year)
     * @param baseYearIncomes each person's return for a base year, as assessed when the year's benefits on it are paid
     * @param residenceCosts the household's rent and property tax for its principal residence in a year; empty before
     *     the projection
     * @param booked what reads a table without booking anything records it here
     * @param estimatedIncomes the statements of estimated income each person could file (OAS Act s. 14)
     * @param gisAdjustments the province's statements filed on a year not yet run, kept for its actual income
     * @param statementsFiled the statements of estimated income filed for a payment period, kept for its other half
     */
    @Builder(toBuilder = true)
    record Inputs(
            Year year,
            LocalDate from,
            List<Taxpayer> people,
            List<Dependant> dependants,
            LifeEvents events,
            YearIncome plannedIncome,
            BaseYearIncomes.AsKnown baseYearIncomes,
            EstimatedIncomes estimatedIncomes,
            GisAdjustments gisAdjustments,
            StatementsFiled statementsFiled,
            Function<Year, Optional<ResidenceCosts>> residenceCosts,
            InflationIndex inflation,
            BookedFlows booked,
            AccountId cashFlowAccountId,
            Map<PersonId, OasOneStartResponse> oasPensions) {

        public Inputs {
            requireNonNull(year);
            requireNonNull(from);
            people = List.copyOf(people);
            dependants = List.copyOf(dependants);
            requireNonNull(events);
            requireNonNull(plannedIncome);
            requireNonNull(baseYearIncomes);
            requireNonNull(estimatedIncomes);
            requireNonNull(gisAdjustments);
            requireNonNull(statementsFiled);
            requireNonNull(residenceCosts);
            requireNonNull(inflation);
            requireNonNull(booked);
            requireNonNull(cashFlowAccountId);
            oasPensions = Map.copyOf(oasPensions);
        }

        boolean isPaid(LocalDate date) {
            return !date.isBefore(from);
        }

        boolean isAliveOn(PersonId id, LocalDate date) {
            return !events.getDeath(id).isBefore(date);
        }

        /** Paid at the cent, as the payer pays it: a calculator gives a month's or a quarter's share of a year. */
        void deposit(
                List<HouseholdFlow.Scheduled> payments,
                LocalDate date,
                PersonId recipient,
                HouseholdFlow.Benefit.Program program,
                Money amount,
                TablesUsed tables) {
            if (amount.isPositive() && isPaid(date)) {
                payments.add(benefit(date, recipient, program, amount, Map.of(), tables));
            }
        }

        HouseholdFlow.Benefit benefit(
                LocalDate date,
                PersonId recipient,
                HouseholdFlow.Benefit.Program program,
                Money amount,
                Map<PersonId, Money> byChild,
                TablesUsed tables) {
            return HouseholdFlow.Benefit.builder()
                    .date(date)
                    .amount(amount)
                    .toAccountId(cashFlowAccountId)
                    .personId(recipient)
                    .program(program)
                    .byChild(byChild)
                    .tables(tables)
                    .build();
        }

        Province provinceOf(PersonId personId) {
            return taxpayer(personId).provinceIn(year);
        }

        /** Their periods abroad as the plan's OAS has them; none without one. */
        List<PeriodAbroad> periodsAbroadOf(PersonId personId) {
            return taxpayer(personId)
                    .findOas()
                    .map(OasPension::getPeriodsAbroad)
                    .orElse(List.of());
        }

        private Taxpayer taxpayer(PersonId personId) {
            for (var person : people) {
                if (person.getId().equals(personId)) {
                    return person;
                }
            }
            throw new IllegalArgumentException(personId + " isn't a taxpayer");
        }
    }
}
