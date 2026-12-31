package com.jagsits.financial.personal.registered;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import lombok.Builder;
import lombok.With;

/**
 * Tax withheld at source on a withdrawal from an RRSP, RRIF or LIF (Reg. 103(4), (6)(d.1)): nothing on its exempt part,
 * then one rate on all of the rest, set by the rest's size (each tier's rate up to its limit, the last tier's above
 * them all), the federal and the province's parts together ({@link LumpSumWithholding#schedule}). A day's withdrawals
 * from an account are one payment: what's asked of it is what a further withdrawal adds to the day's ({@code taken}),
 * the day's total withheld on at its own rate.
 *
 * @param exempt what the day's withdrawals take before anything is withheld (the rest of a RRIF's minimum at its start)
 * @param limits the sizes of the rest where the rate changes, ascending
 * @param rates  each tier's rate, one more than the limits
 * @param taken  what the day's earlier withdrawals from the account took, gross
 */
@With
@Builder(toBuilder = true)
public record WithholdingSchedule(Money exempt, List<Money> limits, List<Rate> rates, Money taken) {

    private static final int CENT_MOVES = 4;

    public static final WithholdingSchedule NONE = WithholdingSchedule.builder()
            .limits(List.of())
            .rates(List.of(Rate.ZERO))
            .build();

    public WithholdingSchedule {
        requireNonNull(exempt);
        requireNonNull(taken);
        limits = List.copyOf(limits);
        rates = List.copyOf(rates);
        if (rates.size() != limits.size() + 1) {
            throw new IllegalArgumentException(
                    "One rate per tier: " + limits.size() + " limits, " + rates.size() + " rates");
        }
    }

    public static WithholdingScheduleBuilder builder() {
        return new WithholdingScheduleBuilder().exempt(Money.ZERO).taken(Money.ZERO);
    }

    Rate rate(Money excess) {
        for (int i = 0; i < limits.size(); i++) {
            if (!excess.isGreaterThan(limits.get(i))) {
                return rates.get(i);
            }
        }
        return rates.getLast();
    }

    private Money taxOnTotal(Money total) {
        Money excess = total.minus(exempt).atLeastZero();
        return excess.times(rate(excess)).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /** The day's total withheld as it's written, to the cent, half up (T4RSP box 30, T4RIF box 28). */
    private Money writtenOnTotal(Money total) {
        return taxOnTotal(total);
    }

    /** What a further withdrawal of `gross` adds to the day's tax as written. */
    public Money on(Money gross) {
        return writtenOnTotal(taken.plus(gross)).minus(writtenOnTotal(taken));
    }

    /**
     * What a further withdrawal of `gross` delivers, as the funding search reads it: by the rate, a straight line
     * between the breaks; the tax's cent is the withdrawal's to make up (forNet).
     */
    public Money netOf(Money gross) {
        return gross.minus(taxOnTotal(taken.plus(gross)).minus(taxOnTotal(taken)));
    }

    /**
     * The withdrawal that delivers `net` more after withholding, at most `available` before it: the day's total grossed
     * up for its rate (the exempt part first, not withheld on), then moved to deliver it exactly with its tax written to
     * the cent (`delivering`). Where `available` stops it short inside a higher tier, it stops at the tier below when
     * that delivers no less: a withdrawal never takes more for less. One that would deliver less than nothing takes
     * nothing.
     */
    public Withdrawal forNet(Money net, Money available) {
        Money takenNet = taken.minus(writtenOnTotal(taken));
        Money totalNet = takenNet.plus(net);
        Money cap = taken.plus(available.atLeastZero());
        Money exemptPart = exempt.min(totalNet).min(cap);
        Money rest = totalNet.minus(exemptPart).atLeastZero();
        Money total = exemptPart;
        if (rest.isPositive()) {
            Money excess = best(grossUp(rest).min(cap.minus(exemptPart)), taken.minus(exemptPart));
            total = delivering(total.plus(excess), totalNet, cap);
        }
        Money gross = total.minus(taken);
        Money tax = writtenOnTotal(total).minus(writtenOnTotal(taken));
        if (!gross.isGreaterThan(Money.ZERO) || tax.isGreaterThan(gross)) {
            return Withdrawal.builder().gross(Money.ZERO).tax(Money.ZERO).build();
        }
        return Withdrawal.builder().gross(gross).tax(tax).build();
    }

    /**
     * A further withdrawal of `gross`, taken for the income it is: all of it while it delivers anything; when the
     * day's total re-rated would make it deliver less than nothing, up to a tier's limit where that delivers no less,
     * or nothing.
     */
    public Withdrawal forGross(Money gross) {
        Money best = gross;
        Money bestNet = netOf(gross);
        if (bestNet.compareTo(Money.ZERO) >= 0) {
            return Withdrawal.builder().gross(gross).tax(on(gross)).build();
        }
        for (var limit : limits) {
            Money at = exempt.plus(limit).minus(taken);
            if (at.isGreaterThan(Money.ZERO) && at.compareTo(gross) < 0) {
                Money atNet = netOf(at);
                if (atNet.compareTo(bestNet) >= 0) {
                    best = at;
                    bestNet = atNet;
                }
            }
        }
        if (bestNet.compareTo(Money.ZERO) < 0) {
            return Withdrawal.builder().gross(Money.ZERO).tax(Money.ZERO).build();
        }
        return Withdrawal.builder().gross(best).tax(on(best)).build();
    }

    /**
     * The day's total, at most `cap`, moved by what its tax written to the cent leaves it short of `totalNet` or past
     * it, while its rate stays the same, until it delivers `totalNet` exactly: each move is under a cent, its tax's
     * cent moving by one at most, so a few suffice. Of the totals tried, the least that delivers it (else the last).
     */
    private Money delivering(Money total, Money totalNet, Money cap) {
        Rate atRate = rate(total.minus(exempt).atLeastZero());
        Money covering = null;
        for (int i = 0; i < CENT_MOVES; i++) {
            Money missing = totalNet.minus(total.minus(writtenOnTotal(total)));
            int sign = missing.compareTo(Money.ZERO);
            if (sign <= 0 && (covering == null || total.compareTo(covering) < 0)) {
                covering = total;
            }
            Money moved = total.plus(missing).min(cap);
            if (sign == 0
                    || moved.compareTo(total) == 0
                    || rate(moved.minus(exempt).atLeastZero()).compareTo(atRate) != 0) {
                break;
            }
            total = moved;
        }
        return covering != null ? covering : total;
    }

    /**
     * The payment above the exempt part, at most `excess`, that delivers the most: `excess`, or a tier's limit below it
     * (no less than `atLeast`, what the day has already taken) when a higher rate on all of it would deliver no more.
     */
    private Money best(Money excess, Money atLeast) {
        Money best = excess;
        Money bestNet = excess.minus(excess.times(rate(excess)).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        for (var limit : limits) {
            if (limit.compareTo(excess) < 0 && limit.compareTo(atLeast) >= 0) {
                Money atLimit = limit.minus(limit.times(rate(limit)).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                if (atLimit.compareTo(bestNet) >= 0) {
                    best = limit;
                    bestNet = atLimit;
                }
            }
        }
        return best;
    }

    public Money grossUp(Money net) {
        Rate rate = rate(net);
        Money gross = net.dividedBy(rate.complement().value()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        for (int i = 0; i < 5 && rate(gross).compareTo(rate) != 0; i++) {
            rate = rate(gross);
            gross = net.dividedBy(rate.complement().value()).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }
        return gross;
    }

    /**
     * The further withdrawal sizes (gross) at which the withholding changes, ascending: between them, what a
     * withdrawal delivers is a straight line (netOf). Empty when nothing is ever withheld.
     */
    public List<Money> breaks() {
        if (rates.stream().noneMatch(Rate::isPositive)) {
            return List.of();
        }
        var breaks = new ArrayList<Money>();
        if (exempt.isGreaterThan(taken)) {
            breaks.add(exempt.minus(taken));
        }
        limits.forEach(limit -> {
            Money at = exempt.plus(limit).minus(taken);
            if (at.isPositive()) {
                breaks.add(at);
            }
        });
        return breaks;
    }

    @Builder(toBuilder = true)
    public record Withdrawal(Money gross, Money tax) {

        public Withdrawal {
            requireNonNull(gross);
            requireNonNull(tax);
        }

        public Money net() {
            return gross.minus(tax);
        }
    }
}
