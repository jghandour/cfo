package com.jagsits.financial.planning.shareholder;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.income.IncomeProjector.IncomeYear;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.trust.Trust;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The tax on split income (TOSI) and the corporation dividends it applies to: a shareholder active in the business or
 * with a declared exclusion is always free of it; the spouse of an active shareholder from the year that shareholder
 * reaches the spouse exclusion age; an adult in a year no related business is carried on; anyone else never. Fixed
 * dividend incomes from plan corporations paid in a TOSI year are split income (taxed at the top rate; T1206) and
 * flagged.
 */
public interface Tosi {

    /** Inputs to {@link #free(FreeInputs)} and {@link #freeThroughTrusts(FreeInputs)}. */
    @Builder(toBuilder = true)
    record FreeInputs(
            List<Corporation> corporations,
            List<Taxpayer> taxpayers,
            List<Dependant> dependants,
            List<Trust> trusts,
            LifeEvents events,
            Timeline timeline,
            Associations associations) {

        public FreeInputs {
            corporations = List.copyOf(corporations);
            taxpayers = List.copyOf(taxpayers);
            dependants = List.copyOf(dependants);
            trusts = List.copyOf(trusts);
            requireNonNull(events);
            requireNonNull(timeline);
            requireNonNull(associations);
        }
    }

    /**
     * corporationId → when its dividends to each person are free of TOSI: from the first year the person is (an active
     * or excluded shareholder, the spouse of an active one at the exclusion age, an heir from the year after the death
     * if the deceased's were free by then), and in any year no related business is carried on, for an adult.
     */
    Map<CorporationId, TosiFree> free(FreeInputs inputs);

    /**
     * corporationId → when what a trust pays out of its dividends to each beneficiary (taxpayer or dependant) is free
     * of TOSI (s. 120.4(1) "split income" (c)); only corporations a trust holds shares of.
     */
    Map<CorporationId, TosiFree> freeThroughTrusts(FreeInputs inputs);

    /** Inputs to {@link #freeIn(FreeInInputs)}. */
    @Builder(toBuilder = true)
    record FreeInInputs(
            Year year,
            Year firstYear,
            LocalDate asOf,
            Shareholders shareholders,
            Corporation payer,
            Map<LocalDate, Map<PersonId, Rate>> holdings,
            List<Corporation> corporations,
            List<Taxpayer> taxpayers,
            List<Dependant> dependants,
            List<Trust> trusts,
            LifeEvents events,
            Associations associations,
            Associations.@Nullable Worth worth) {

        public FreeInInputs {
            requireNonNull(year);
            requireNonNull(firstYear);
            requireNonNull(asOf);
            requireNonNull(shareholders);
            requireNonNull(payer);
            holdings = Maps.copyOf(holdings);
            corporations = List.copyOf(corporations);
            taxpayers = List.copyOf(taxpayers);
            dependants = List.copyOf(dependants);
            trusts = List.copyOf(trusts);
            requireNonNull(events);
            requireNonNull(associations);
        }
    }

    /**
     * Who among the taxpayers and dependants is free of TOSI on the payer's dividends received on the day (a dividend
     * in its part of the year: "excluded shares" (b) reads the holders immediately before it, those on the day), its
     * holders valued as given: each part of the year's, by the day it starts (January 1 the first); the plan's first
     * year for the years worked in a business before it; the classes valued for "excluded shares" (b) by what the
     * corporations were worth at the year before's end (null: as the year's association request values them).
     */
    Set<PersonId> freeIn(FreeInInputs request);

    /**
     * year → personId → dividend incomes from plan corporations paid in a year TOSI applies to the person: taxed as
     * split income.
     */
    Map<Year, Map<PersonId, SplitDividends>> splitDividends(
            List<Income> incomes, Map<CorporationId, TosiFree> free, List<IncomeYear> incomeYears);

    /**
     * A dividend income from a corporation in the plan, paid in a year TOSI would apply: flagged once per income.
     */
    List<Warning> warnings(
            List<Income> incomes,
            Map<CorporationId, TosiFree> free,
            List<IncomeYear> incomeYears,
            Function<PersonId, String> personName,
            Function<CorporationId, String> corporationName);
}
