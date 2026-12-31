package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.Id;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.CarriedForward;
import com.jagsits.financial.personal.tax.PersonalTaxEngine;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.T1ALossCarryback;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import java.time.Year;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;

/**
 * What each year's returns carry into the next, by year, for every person ({@link CarriedIn}): the household's
 * donations and each person's own gifts (five years, s. 118.1(1) "total charitable gifts"), minimum tax (seven, T691
 * Part 8), unused tuition amounts (ITA s. 118.61(1)), the province's tuition credits and the losses (net capital losses
 * as the taxable part, as their tax gives them, and the pre-1986 capital loss balance, s. 111(8)), oldest used first;
 * what's older expires. A year is known once the year before has been carried out.
 */
final class CarryForwardBooks {

    private final PersonalTaxEngine taxEngine;
    private final PersonalTaxRules taxRules;
    private final List<PersonId> everyone;
    private final List<Warning> warnings;

    private final Map<TaxYear, CarriedIn> carriedIn = new HashMap<>();
    /**
     * Year → of each person's estate's gifts the year's returns had (their year of death's, or carried back to the year
     * before), those they left: the estate's T3s' to claim (s. 118.1(1) "total charitable gifts" (c)(ii)).
     */
    private final Map<TaxYear, Map<PersonId, Money>> estateGiftsLeft = new HashMap<>();

    /**
     * @param warnings where an expiry is reported, the household's own
     */
    CarryForwardBooks(
            PersonalTaxEngine taxEngine, PersonalTaxRules taxRules, Timeline timeline, List<Warning> warnings) {
        this.taxEngine = taxEngine;
        this.taxRules = taxRules;
        this.warnings = warnings;
        this.everyone = timeline.people().stream().map(Taxpayer::getId).toList();
        open(timeline);
    }

    private void open(Timeline timeline) {
        Year start = timeline.getStartYear();
        var openingDonations = new TreeMap<Year, Money>();
        var openingMinimumTax = new LinkedHashMap<PersonId, Map<Year, Money>>();
        var openingCapitalLosses = new HashMap<PersonId, Map<Year, Money>>();
        var openingTuition = new HashMap<PersonId, Money>();
        var openingProvincialTuition = new HashMap<PersonId, Money>();
        var openingNonCapitalLosses = new HashMap<PersonId, Map<Year, Money>>();
        var openingPre1986Balance = new HashMap<PersonId, Money>();
        for (var person : timeline.people()) {
            person.getOpening()
                    .getDonations()
                    .forEach((year, amount) -> openingDonations.merge(year, amount, Money::plus));
            openingMinimumTax.put(person.getId(), person.getOpening().getMinimumTaxCarryover());
            openingCapitalLosses.put(person.getId(), person.getOpening().getNetCapitalLosses());
            openingTuition.put(person.getId(), person.getOpening().getTuitionCarriedForward());
            openingProvincialTuition.put(person.getId(), person.getOpening().getProvincialTuitionCarriedForward());
            openingNonCapitalLosses.put(person.getId(), person.getOpening().getNonCapitalLosses());
            openingPre1986Balance.put(person.getId(), person.getOpening().getPre1986CapitalLossBalance());
        }
        var opening = taxEngine.carriedIn(start, openingDonations, Map.of(), openingMinimumTax);
        opening.minimumTaxExpired()
                .forEach((personId, expired) -> expiredBeforeStart(
                        start,
                        expired,
                        taxRules.minimumTaxCarryForwardYears(start),
                        "MINIMUM_TAX_EXPIRED",
                        List.of(personId)));
        expiredBeforeStart(
                start,
                opening.donationsExpired(),
                taxRules.donationCarryForwardYears(start),
                "DONATIONS_EXPIRED",
                List.of());
        carriedIn.put(
                taxYear(start),
                CarriedIn.builder()
                        .donations(opening.donations())
                        .ownGifts(forEveryone(opening.ownDonations(), Map.of()))
                        .giftsLeftBack(Map.of())
                        .minimumTax(forEveryone(opening.minimumTax(), Map.of()))
                        .tuition(openingTuition)
                        .provincialTuition(openingProvincialTuition)
                        .netCapitalLosses(openingCapitalLosses)
                        .pre1986CapitalLossBalance(openingPre1986Balance)
                        .nonCapitalLosses(openingNonCapitalLosses)
                        .build());
    }

    private void expiredBeforeStart(Year start, Money expired, int years, String code, List<Id> about) {
        if (!expired.isZero()) {
            warnings.add(Warning.builder()
                    .year(start)
                    .code(code)
                    .about(about)
                    .amount(expired)
                    .message("Carried forward from more than %s years before the start: expired, so not used."
                            .formatted(years))
                    .build());
        }
    }

    /** What the year carries in; a year's tax is worked from it, so the year before must be carried out. */
    CarriedIn carriedIn(Year year) {
        var carried = carriedIn.get(taxYear(year));
        if (carried == null) {
            throw new IllegalStateException("%s's tax asked for before what it carries in is known: %s isn't committed"
                    .formatted(year, year.minusYears(1)));
        }
        return carried;
    }

    /** Of each person's estate's gifts the year's returns, as last committed, had, those they left. */
    Map<PersonId, Money> estateGiftsLeft(Year year) {
        return estateGiftsLeft.getOrDefault(taxYear(year), Map.of());
    }

    /**
     * What the year's returns carry into the next: donations not claimed, minimum tax not recovered, tuition and
     * losses not used (less those carried back); with {@code warn}, what expired.
     *
     * @param yearGifts the year's pooled and own gifts
     * @param carriedBack each person's T1A: the losses of the year carried back to earlier years
     * @param giftsOfYearAfter each person's gifts of the next year, their year of death, carried back to the year's
     *     pool: the last it claims (s. 118.1(2.1)), and what it leaves of them the next year's again, the person's own
     * @return each person's T1A as the calculator granted it
     */
    Map<PersonId, T1ALossCarryback> carryOut(
            Year year,
            PersonalTaxEngine.Household household,
            YearGifts yearGifts,
            Map<PersonId, T1ALossCarryback> carriedBack,
            Map<PersonId, Money> giftsOfYearAfter,
            boolean warn) {
        var next = year.plusYears(1);
        var carried = carried(year, household, yearGifts.pooled(), yearGifts.ownLeft(), carriedBack, giftsOfYearAfter);
        // What the year leaves of the gifts carried back to it (a rework since lowered what it may claim) is the year
        // of death's again, of that year, not carried in (s. 118.1(1) "total charitable gifts": the five years before).
        var own = new LinkedHashMap<PersonId, Map<Year, Money>>();
        var leftBack = new LinkedHashMap<PersonId, Money>();
        carried.ownDonations().forEach((personId, byYear) -> {
            var kept = new TreeMap<>(byYear);
            Money left = kept.remove(next);
            if (left != null && left.isPositive()) {
                leftBack.put(personId, left);
            }
            own.put(personId, kept);
        });
        estateGiftsLeft.put(taxYear(year), carried.estateGifts());
        if (warn) {
            warnOfExpiry(year, carried.donationsExpired(), carried.minimumTaxExpired());
        }
        carriedIn.put(
                taxYear(next),
                CarriedIn.builder()
                        .donations(carried.donations())
                        .ownGifts(forEveryone(own, Map.of()))
                        .giftsLeftBack(leftBack)
                        .minimumTax(forEveryone(carried.minimumTax(), Map.of()))
                        .tuition(forEveryone(carried.tuition(), Money.ZERO))
                        .provincialTuition(forEveryone(carried.provincialTuition(), Money.ZERO))
                        .netCapitalLosses(forEveryone(carried.netCapitalLosses(), Map.of()))
                        .pre1986CapitalLossBalance(forEveryone(carried.pre1986CapitalLossBalance(), Money.ZERO))
                        .nonCapitalLosses(forEveryone(carried.nonCapitalLosses(), Map.of()))
                        .build());
        return carried.lossCarrybacks();
    }

    /**
     * What the year's returns carry into the next ({@link #carryOut}), nothing recorded: each person's gifts of the next
     * year carried back to the year ({@code giftsOfYearAfter}) in their own pool as of that year, the newest.
     */
    CarriedForward carried(
            Year year,
            PersonalTaxEngine.Household household,
            Money pooledGifts,
            Map<PersonId, Money> ownGiftsInYear,
            Map<PersonId, T1ALossCarryback> carriedBack,
            Map<PersonId, Money> giftsOfYearAfter) {
        var carriedIntoYear = getRequired(carriedIn, taxYear(year));
        var own = carriedIntoYear.ownGifts();
        if (!giftsOfYearAfter.isEmpty()) {
            var with = new LinkedHashMap<>(own);
            giftsOfYearAfter.forEach((personId, gifts) -> {
                var byYear = new TreeMap<>(with.getOrDefault(personId, Map.of()));
                byYear.merge(year.plusYears(1), gifts, Money::plus);
                with.put(personId, byYear);
            });
            own = with;
        }
        return taxEngine.carriedForward(
                year,
                PersonalTaxEngine.CarryForwardInputs.builder()
                        .donations(carriedIntoYear.donations())
                        .donated(pooledGifts)
                        .ownDonations(own)
                        .ownDonated(ownGiftsInYear)
                        .minimumTax(carriedIntoYear.minimumTax())
                        .carrybacks(carriedBack)
                        .build(),
                household);
    }

    private void warnOfExpiry(Year year, Money donationsExpired, Map<PersonId, Money> minimumTaxExpired) {
        if (!donationsExpired.isZero()) {
            warnings.add(Warning.builder()
                    .year(year)
                    .code("DONATIONS_EXPIRED")
                    .about(List.of())
                    .amount(donationsExpired)
                    .message(
                            "Donations made %s years ago expire unclaimed: no year's tax could use them (each year claims what federal tax can use, up to 75%% of net income)."
                                    .formatted(taxRules.donationCarryForwardYears(year)))
                    .build());
        }
        minimumTaxExpired.forEach((personId, expired) -> {
            if (!expired.isZero()) {
                warnings.add(Warning.builder()
                        .year(year)
                        .code("MINIMUM_TAX_EXPIRED")
                        .about(List.of(personId))
                        .amount(expired)
                        .message(
                                "Alternative minimum tax paid %s years ago expires unrecovered: no year since had regular tax above its minimum amount."
                                        .formatted(taxRules.minimumTaxCarryForwardYears(year)))
                        .build());
            }
        });
    }

    private <V> Map<PersonId, V> forEveryone(Map<PersonId, V> byPerson, V none) {
        var all = new LinkedHashMap<PersonId, V>();
        everyone.forEach(personId -> all.put(personId, byPerson.getOrDefault(personId, none)));
        return all;
    }

    /** A person's taxation year: the calendar year (ITA s. 249(1)(b)). */
    private static TaxYear taxYear(Year year) {
        return TaxYear.calendar(year);
    }

    Snapshot snapshot() {
        return new Snapshot(new HashMap<>(carriedIn), new HashMap<>(estateGiftsLeft));
    }

    void restore(Snapshot snapshot) {
        carriedIn.clear();
        carriedIn.putAll(snapshot.carriedIn);
        estateGiftsLeft.clear();
        estateGiftsLeft.putAll(snapshot.estateGiftsLeft);
    }

    @RequiredArgsConstructor
    static final class Snapshot {
        private final Map<TaxYear, CarriedIn> carriedIn;
        private final Map<TaxYear, Map<PersonId, Money>> estateGiftsLeft;
    }
}
