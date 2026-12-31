package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.solver.Convergence;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.corporate.tax.ReassessmentChange;
import com.jagsits.financial.planning.common.RoundChange;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Builder;

/**
 * The returns a run of the plan reassessed across year ends, the plan run again until none is: a member of an
 * associated group whose taxation year ends before another's in the calendar year files on the group's agreement as the
 * plan's last run had it, and is reassessed where the agreement as the calendar year's last member files it differs
 * (CorporationsYear.reassessedAcross; s. 125(3)). The reassessment moves the year's RDTOH and GRIP at its end and its
 * instalment base, on which its next year has already typed its dividends and paid its instalments, so a run with one
 * isn't the plan's answer: the next run files the earlier member on this run's agreement, and the reassessment is nil
 * where the agreement stays.
 *
 * <p>The turning rule: an agreement that depends on what it decides (two members whose incomes are a near tie, the
 * larger first) can flip from run to run, each run's reassessment the reverse of the last. Once a member's reassessment
 * for a year changes sign between runs it no longer counts as a change, as a payment's cap that turns back only falls
 * (PaymentRounds.recap), so the runs end. What then stands in the last run, or at the runs' limit, is the reassessment
 * as booked, with a warning ({@link Solver#CORPORATE_YEARS}).
 */
final class YearsReassessedAcross {

    /** A member's return for its taxation year ending in a calendar year, by whether group or holder reassessment. */
    @Builder(toBuilder = true)
    private record Key(CorporationId id, Year year, boolean holder) {
        private Key {
            requireNonNull(id);
            requireNonNull(year);
        }
    }

    /** Whether each one's last reassessment, of the runs so far, added to its net tax or its pools. */
    private final Map<Key, Boolean> raised = new HashMap<>();

    /** Those whose reassessment changed sign between runs: no longer a change. */
    private final Set<Key> turned = new HashSet<>();

    YearsReassessedAcross copy() {
        var out = new YearsReassessedAcross();
        out.raised.putAll(raised);
        out.turned.addAll(turned);
        return out;
    }

    /**
     * What a run's reassessments across year ends change for the next: each one's measure, but for one that has turned.
     * None for a run with none (every plan whose years all end December 31).
     */
    RoundChange recap(List<CorporationsYear> years) {
        var change = RoundChange.NONE;
        for (var year : years) {
            for (var entry : year.reassessedAcross().entrySet()) {
                change = change.plus(record(
                        Key.builder()
                                .id(entry.getKey())
                                .year(year.year())
                                .holder(false)
                                .build(),
                        entry.getValue()));
            }
        }
        for (var entry : aggregateHolders(years).entrySet()) {
            change = change.plus(record(entry.getKey(), entry.getValue()));
        }
        return change;
    }

    private RoundChange record(Key key, ReassessmentChange reassessment) {
        Money measure = measure(reassessment);
        if (measure.isZero()) {
            return RoundChange.NONE;
        }
        Boolean before = raised.put(key, measure.isPositive());
        if (before != null && before != measure.isPositive()) {
            turned.add(key);
        }
        return turned.contains(key) ? RoundChange.NONE : RoundChange.of(key.year(), measure.abs());
    }

    /**
     * The reassessments across year ends the last run booked, each warned of: one that turned, or one the runs' limit
     * left. None where the runs settled with none.
     *
     * @param runs the most runs of the plan there are
     */
    static List<Warning> warnings(List<CorporationsYear> years, int runs) {
        var warnings = new ArrayList<Warning>();
        for (var year : years) {
            for (var entry : year.reassessedAcross().entrySet()) {
                addWarning(warnings, year.year(), entry.getKey(), entry.getValue(), runs);
            }
        }
        aggregateHolders(years).forEach((key, change) -> addWarning(warnings, key.year(), key.id(), change, runs));
        return warnings;
    }

    /** Sums multiple provisional holder reassessments sharing {@code (corporationId, taxYear)} within one run. */
    private static Map<Key, ReassessmentChange> aggregateHolders(List<CorporationsYear> years) {
        Map<Key, ReassessmentChange> aggregated = Map.of();
        for (var year : years) {
            if (year.holderReassessedAcross().isEmpty()) {
                continue;
            }
            if (aggregated.isEmpty()) {
                aggregated = new LinkedHashMap<>();
            }
            for (var held : year.holderReassessedAcross()) {
                var key = Key.builder()
                        .id(held.corporationId())
                        .year(held.taxYear().endsIn())
                        .holder(true)
                        .build();
                aggregated.merge(key, held.change(), ReassessmentChange::plus);
            }
        }
        return aggregated;
    }

    private static void addWarning(
            List<Warning> warnings, Year year, CorporationId id, ReassessmentChange change, int runs) {
        Money measure = measure(change);
        if (measure.isZero()) {
            return;
        }
        warnings.add(Solver.CORPORATE_YEARS.notSettled(
                year,
                List.of(id),
                Convergence.builder()
                        .measure(Solver.CORPORATE_YEARS.measure())
                        .steps(runs)
                        .limit(runs)
                        .missed(measure.abs())
                        .build()));
    }

    /**
     * A reassessment's size and direction: its net tax's change, else (the tax the same to the cent) the largest of its
     * GRIP's and its RDTOHs' at the year's end, which next year opens with.
     */
    private static Money measure(ReassessmentChange change) {
        if (!change.netTax().isZero()) {
            return change.netTax();
        }
        Money largest = change.grip();
        for (var pool : List.of(change.eligibleRdtohAfterRefund(), change.nonEligibleRdtohAfterRefund())) {
            if (pool.abs().isGreaterThan(largest.abs())) {
                largest = pool;
            }
        }
        return largest;
    }
}
