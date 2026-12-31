package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.estate.SharesAtDeath;
import com.jagsits.financial.planning.common.RoundChange;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.shareholder.ClassDividendPayouts.NonEligibleShares;
import com.jagsits.financial.planning.shareholder.SharesAtLastDeath;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The earlier estates' shares the corporations they hold part of redeem the day after the year of the death
 * (EarlierEstates, s. 84(3)), as the shares at death calculator works them from the death year's close: found after a
 * run (PlanEstates.earlierRedemptions) and fed into the next across {@link PaymentRounds} until settled, as
 * {@link FirstDeaths} are. The death year doesn't read the redemption, booked in the next year, so the first run has
 * none: its corporations' next year still has the estate a holder; the second pays the price worked from the first's
 * close, and settles where that close doesn't move. Where the redemption year's end finds the eligible part's
 * designation excessive (s. 89(1); docs/model/shares-at-death.md, In the projection), the run elects the redemption's
 * part of the excess as it elects any dividend's (DividendElections, s. 185.1(2)): the next run books it as a separate
 * non-eligible dividend, and the next call is given the eligible part as retyped, with the way and s. 83(2) held as the
 * call before chose them (PlanEstates.HeldRedemption), held from then on; a third run settles it.
 */
final class EarlierRedemptions {

    /** By corporation, the holders as the plan lists them whose shares the estate held, and the day (EarlierEstates). */
    private final Map<CorporationId, Map<PartyId, LocalDate>> holders;

    private Map<CorporationId, Row> rows;

    EarlierRedemptions(Map<CorporationId, Map<PartyId, LocalDate>> holders) {
        this(Map.copyOf(holders), Map.of());
    }

    private EarlierRedemptions(Map<CorporationId, Map<PartyId, LocalDate>> holders, Map<CorporationId, Row> rows) {
        this.holders = holders;
        this.rows = rows;
    }

    /** The redemptions as they stand, kept apart from the recaps that follow: what a run was given. */
    EarlierRedemptions copy() {
        return new EarlierRedemptions(holders, rows);
    }

    /**
     * A redemption as the calculator worked it: whose estate, its Redeemed row and the way the estate took; what the
     * corporation designated eligible of it, and what of that it elects to pay as non-eligible (s. 185.1(2)), as the next
     * run books it; and the choices the call was given held, where it was.
     *
     * @param designated the eligible part the call held to (the calculator's before any retype, kept once retyped)
     * @param elected    of {@code designated}, what the run elects to pay as a separate non-eligible dividend
     */
    @Builder(toBuilder = true)
    record Row(
            PersonId deceased,
            SharesAtDeath.Redeemed redeemed,
            SharesAtDeath.Way way,
            Money designated,
            Money elected,
            PlanEstates.@Nullable HeldRedemption held) {
        Row {
            requireNonNull(deceased);
            requireNonNull(redeemed);
            requireNonNull(way);
            requireNonNull(designated);
            requireNonNull(elected);
        }
    }

    /** By corporation, the holders whose shares it redeemed from the day, where the run pays a redemption. */
    Map<CorporationId, Map<PartyId, LocalDate>> redeemed() {
        var redeemed = new LinkedHashMap<CorporationId, Map<PartyId, LocalDate>>();
        rows.keySet().forEach(id -> {
            var held = holders.get(id);
            if (held != null) {
                redeemed.put(id, held);
            }
        });
        return redeemed;
    }

    /** By corporation, the redemptions whose choices the calls were given held (PlanEstates.HeldRedemption). */
    Map<CorporationId, PlanEstates.HeldRedemption> held() {
        var held = new LinkedHashMap<CorporationId, PlanEstates.HeldRedemption>();
        rows.forEach((id, row) -> {
            if (row.held() != null) {
                held.put(id, row.held());
            }
        });
        return held;
    }

    /**
     * Each redemption's payment, the corporation's first of its year (CorporateFlow.EstateRedemption): its taxable part
     * the calculator's, of it the eligible part as designated, what the corporation elects of it paid as a separate
     * non-eligible dividend (s. 185.1(2)).
     */
    List<CorporateFlow.EstateRedemption> flows() {
        var flows = new ArrayList<CorporateFlow.EstateRedemption>();
        rows.forEach((id, row) -> {
            var r = row.redeemed();
            Money taxable = r.eligibleDividend().plus(r.nonEligibleDividend());
            flows.add(CorporateFlow.EstateRedemption.builder()
                    .date(r.date())
                    .amount(r.price())
                    .corporationId(id)
                    .deceasedId(row.deceased())
                    .paidUpCapital(r.paidUpCapital())
                    .statedCapital(r.statedCapital())
                    .capitalDividend(r.capitalDividend())
                    .eligibleDividend(row.designated().minus(row.elected()))
                    .eligibleElected(row.elected())
                    .nonEligibleDividend(taxable.minus(row.designated()))
                    .subsection83_2Elected(r.subsection83_2Elected())
                    .build());
        });
        return flows;
    }

    /**
     * The redemptions worked out again from the last run, and the largest change in a price or a part of one: each
     * whose eligible part the run's year end found excessive ({@code elections}: its day's share elected, s. 185.1(2)),
     * or held before, asked with its choices held and its eligible part as retyped (PlanEstates.HeldRedemption).
     *
     * @param ask the calls, given the redemptions held
     */
    RoundChange recap(
            NonEligibleShares elections,
            Function<Map<CorporationId, PlanEstates.HeldRedemption>, Map<Year, SharesAtLastDeath.Result>> ask) {
        var held = new LinkedHashMap<CorporationId, PlanEstates.HeldRedemption>();
        var elected = new LinkedHashMap<CorporationId, Money>();
        rows.forEach((id, row) -> {
            var share = elections.of(id, row.redeemed().date(), DividendType.ELIGIBLE);
            var was = row.held();
            if (was == null && !share.isPositive()) {
                return;
            }
            Money part = row.designated().times(share);
            elected.put(id, part);
            // Within the taxable part as the last call worked it: a designation past it the calculator refuses.
            var r = row.redeemed();
            Money taxable = r.eligibleDividend().plus(r.nonEligibleDividend());
            held.put(
                    id,
                    PlanEstates.HeldRedemption.builder()
                            .way(was != null ? was.way() : row.way())
                            .eligibleDividendDesignated(
                                    row.designated().minus(part).min(taxable))
                            .build());
        });
        // A redemption held keeps the eligible part it was designated, of which the next run pays the elected part as
        // non-eligible.
        var after = rows(ask.apply(held));
        after.replaceAll((id, row) -> {
            var choices = held.get(id);
            var before = rows.get(id);
            return choices == null || before == null
                    ? row
                    : row.toBuilder()
                            .designated(before.designated())
                            .elected(getRequired(elected, id))
                            .held(choices)
                            .build();
        });
        var change = RoundChange.NONE;
        var ids = new LinkedHashSet<>(rows.keySet());
        ids.addAll(after.keySet());
        for (var id : ids) {
            var before = rows.get(id);
            var now = after.get(id);
            var was = figures(before);
            var is = figures(now);
            Money moved = Money.ZERO;
            for (int i = 0; i < is.size(); i++) {
                moved = moved.max(is.get(i).minus(was.get(i)).abs());
            }
            if (moved.isPositive()) {
                var r = now != null ? now.redeemed() : requireNonNull(before).redeemed();
                change = change.plus(RoundChange.of(Year.from(r.date()), moved));
            }
        }
        rows = after;
        return change;
    }

    /** Its price and the parts the run books: what a round's change is measured on. */
    private static List<Money> figures(@Nullable Row row) {
        if (row == null) {
            return List.of(Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO);
        }
        var r = row.redeemed();
        return List.of(
                r.price(),
                r.paidUpCapital(),
                r.statedCapital(),
                r.capitalDividend(),
                r.eligibleDividend(),
                r.nonEligibleDividend());
    }

    private static Map<CorporationId, Row> rows(Map<Year, SharesAtLastDeath.Result> results) {
        var rows = new LinkedHashMap<CorporationId, Row>();
        for (var result : results.values()) {
            var answer = result.answer();
            if (answer == null) {
                continue;
            }
            answer.deceased()
                    .forEach((deceased, died) -> died.holdings().forEach((id, holding) -> {
                        var redeemed = holding.redemption();
                        if (redeemed != null) {
                            rows.put(
                                    id,
                                    Row.builder()
                                            .deceased(deceased)
                                            .redeemed(redeemed)
                                            .way(died.way())
                                            .designated(redeemed.eligibleDividend())
                                            .elected(Money.ZERO)
                                            .build());
                        }
                    }));
        }
        return rows;
    }
}
