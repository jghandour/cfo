package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import org.jspecify.annotations.Nullable;

/**
 * Each of the plan's corporations' taxation years: the one ending in a calendar year, the one
 * holding a day, and the one as filed where a closing cuts it short (ITA s. 249(1)(a), 125(5)(b)).
 */
final class TaxationYears {
    private final List<Corporation> corporations;
    private final LifeEvents events;
    private final Associations associations;
    private final Map<CorporationId, CorporationState> states;

    TaxationYears(SimulationBooks books) {
        this.corporations = books.corporations();
        this.events = books.events();
        this.associations = books.associations();
        this.states = books.states();
    }

    /**
     * The corporations with a taxation year in the year: those an earlier death's estate hasn't wound up by then.
     */
    List<Corporation> corporationsIn(Year y) {
        return corporations.stream()
                .filter(c -> !events.dissolvedBy(c.getId(), y))
                .toList();
    }

    Corporation getCorporation(CorporationId id) {
        return corporations.stream()
                .filter(c -> c.getId().equals(id))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("No corporation with id " + id));
    }

    TaxYear taxYear(CorporationId id, Year y) {
        return getRequired(states, id).taxYearEndingIn(y);
    }

    /**
     * The taxation year as filed for {@code id} starting from its regular {@code regular}: shortened to its closing
     * day when its closing falls in an earlier calendar year than its regular year end (e.g. a June 30 corporation
     * closing on September 30 or December 31: a short taxation year ending on the closing day, ITA s. 125(5)(b),
     * 249(1.1)). A closing in the same calendar year as the regular year end keeps the regular year end.
     */
    TaxYear filedTaxYear(CorporationId id, TaxYear regular) {
        return events.findClosing(id)
                .filter(regular::contains)
                .filter(day -> Year.from(day).isBefore(Year.from(regular.end())))
                .map(day -> regular.toBuilder().end(day).build())
                .orElse(regular);
    }

    TaxYear taxYearOf(CorporationId corporationId, LocalDate day) {
        var regular = getRequired(states, corporationId).taxYearContaining(day);
        var filed = filedTaxYear(corporationId, regular);
        return filed.contains(day) ? filed : regular;
    }

    LocalDate lastDayOf(CorporationId id, TaxYear taxYear) {
        return events.findClosing(id).filter(taxYear::contains).orElse(taxYear.end());
    }

    /** Whether one of its taxation years ends in the calendar year: none past its closing. */
    boolean endsIn(Corporation c, Year y) {
        return states.containsKey(c.getId())
                && events.findClosing(c.getId())
                        .filter(day -> day.isBefore(y.atDay(1)))
                        .isEmpty();
    }

    /**
     * Each other corporation associated with {@code c} at the end of that associate's own last fiscal year ending in
     * {@code threshold}, with that fiscal year (shortened to its closing day when it closed in {@code threshold}:
     * Streamlined Accounting (GST/HST) Regulations s. 2(3)(b), ETA s. 249(1)(b)).
     */
    List<HstRequests.AssociateYear> associatesInThreshold(Corporation c, TaxYear threshold) {
        var result = new ArrayList<HstRequests.AssociateYear>();
        for (var other : corporations) {
            if (other.getId().equals(c.getId())) {
                continue;
            }
            var last = HstRequests.lastFiscalYearPeriodEndingIn(
                            other, threshold, events.findLastDay(other.getId()).orElse(null))
                    .orElse(null);
            if (last != null && associations.associatesAtEndOf(c.getId(), last).contains(other.getId())) {
                result.add(HstRequests.AssociateYear.builder()
                        .corporation(other)
                        .lastFiscalYear(last)
                        .build());
            }
        }
        return List.copyOf(result);
    }

    /**
     * The placeholder post-close taxation year following a closed year: starts the day after {@code closedYear}
     * (so a short closing year ending mid-year doesn't overlap its own next year and has {@code closed = true})
     * and ends on the regular year end in the following calendar year.
     */
    static TaxYear nextAfterClosing(Corporation c, TaxYear closedYear) {
        var regularNext = c.taxYearAfter(closedYear);
        LocalDate dayAfter = closedYear.end().plusDays(1);
        return dayAfter.isAfter(regularNext.start())
                ? regularNext.toBuilder().start(dayAfter).build()
                : regularNext;
    }

    static CorporationState.@Nullable ClosedYear firstClosedIn(CorporationState state, Year y) {
        for (var closed : state.closedYears()) {
            if (Year.from(closed.taxYear().end()).equals(y)) {
                return closed;
            }
        }
        return null;
    }

    /**
     * The household year's flows dated in a taxation year, those the year's run takes: every one, as given, for a
     * year ending December 31.
     */
    static List<CorporateFlow.Scheduled> datedIn(TaxYear taxYear, List<CorporateFlow.Scheduled> flows) {
        for (int i = 0; i < flows.size(); i++) {
            if (!taxYear.contains(flows.get(i).date())) {
                return flows.stream().filter(f -> taxYear.contains(f.date())).toList();
            }
        }
        return flows;
    }

    /**
     * The calendar years' payrolls a taxation year's days touch: the household's year's, the one every year ending
     * December 31 holds.
     */
    static Map<Year, CorporatePayrolls.Paid> payrollsOf(CorporatePayrolls.@Nullable Paid paid) {
        return paid == null ? Map.of() : Map.of(paid.year(), paid);
    }
}
