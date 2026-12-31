package com.jagsits.financial.common;

import static com.jagsits.financial.common.CarryBackWindow.YEARS;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Predicate;
import lombok.Builder;

/**
 * Where a year's loss goes back to (ITA s. 111(1)(a), (b)), a person's and a corporation's alike: of the three years
 * before that were filed, each time the one that gives back the most tax per dollar of the loss it deducts, as much as
 * it deducts, and only where it gives some, until none does or the loss is used. The search, not
 * {@code corporate.tax.CarryBack}, the amounts a corporate tax request carries back (Schedule 4).
 */
public final class CarryBack {

    private CarryBack() {}

    @Builder(toBuilder = true)
    public record Trial(Money used, Money saving) {

        public Trial {
            requireNonNull(used);
            requireNonNull(saving);
        }
    }

    /**
     * A preceding year the loss went to, and what it used and gave back there.
     *
     * @param year the year: a person's calendar year, a corporation's own taxation year as its calculator names it
     */
    @Builder(toBuilder = true)
    public record Applied<Y>(Y year, Money used, Money saving) {

        public Applied {
            requireNonNull(year);
            requireNonNull(used);
            requireNonNull(saving);
        }
    }

    @Builder(toBuilder = true)
    public record Carried(Map<Year, Money> to, Money refund) {

        public Carried {
            to = unmodifiableMap(new LinkedHashMap<>(to));
            requireNonNull(refund);
        }

        public static Carried of(List<Applied<Year>> applied) {
            var to = new TreeMap<Year, Money>();
            applied.forEach(a -> to.put(a.year(), a.used()));
            return Carried.builder()
                    .to(to)
                    .refund(applied.stream().map(Applied::saving).collect(Money.summing()))
                    .build();
        }
    }

    /**
     * The years the loss goes back to, in the order chosen, each applied before the next is tried.
     *
     * @param filed whether a year before was filed (a year before the plan wasn't)
     * @param trial what a year would do with what's left of the loss, as the carry-backs applied so far leave it
     * @param apply carries the chosen part back, before the next is tried
     */
    public static List<Applied<Year>> search(
            Year year,
            Predicate<Year> filed,
            Money loss,
            BiFunction<Year, Money, Trial> trial,
            Consumer<Applied<Year>> apply) {
        var years = new ArrayList<Year>();
        for (Year earlier = year.minusYears(YEARS); earlier.isBefore(year); earlier = earlier.plusYears(1)) {
            years.add(earlier);
        }
        return search(years, filed, loss, trial, apply);
    }

    /**
     * As {@link #search(Year, Predicate, Money, BiFunction, Consumer)}, over {@code years}, the taxpayer's own
     * preceding taxation years, oldest first, each as its calculator names it: a corporation's, two of which may end in
     * one calendar year, by what files it.
     */
    public static <Y> List<Applied<Y>> search(
            List<Y> years,
            Predicate<Y> filed,
            Money loss,
            BiFunction<Y, Money, Trial> trial,
            Consumer<Applied<Y>> apply) {
        var candidates = new ArrayList<Y>();
        for (Y earlier : years) {
            if (filed.test(earlier)) {
                candidates.add(earlier);
            }
        }
        return searchAmong(candidates, loss, trial, apply);
    }

    /**
     * The years among {@code destinations} the loss goes to, in the order chosen, each applied before the next is
     * tried: {@link #search}'s choice, its destinations given (a person's year of death or the year before is one more
     * beside the years before it, s. 111(2)). Of two giving back as much a dollar, the first.
     */
    public static <Y> List<Applied<Y>> searchAmong(
            List<Y> destinations, Money loss, BiFunction<Y, Money, Trial> trial, Consumer<Applied<Y>> apply) {
        var candidates = new ArrayList<>(destinations);
        var applied = new ArrayList<Applied<Y>>();
        Money left = loss;
        while (left.isPositive() && !candidates.isEmpty()) {
            Applied<Y> best = null;
            for (var earlier : candidates) {
                var tried = trial.apply(earlier, left);
                if (tried.used().isPositive()
                        && tried.saving().isPositive()
                        && (best == null
                                || tried.saving()
                                                .ratioTo(tried.used())
                                                .compareTo(best.saving().ratioTo(best.used()))
                                        > 0)) {
                    best = Applied.<Y>builder()
                            .year(earlier)
                            .used(tried.used())
                            .saving(tried.saving())
                            .build();
                }
            }
            if (best == null) {
                break;
            }
            if (best.used().isLessThan(left)) {
                best = claimed(trial, best);
            }
            apply.accept(best);
            applied.add(best);
            left = left.minus(best.used());
            candidates.remove(best.year());
        }
        return applied;
    }

    /**
     * The year's return on what it claims (s. 111(1): "such portion as the taxpayer may claim"), where it deducts less
     * than was tried: the return on the claim isn't always the one on the whole loss (with taxable income left, a
     * credit the whole loss took away can be used again), and what's carried back is the claim. The claim deducts in
     * full there: income only rises with less loss deducted.
     */
    private static <Y> Applied<Y> claimed(BiFunction<Y, Money, Trial> trial, Applied<Y> tried) {
        var claim = trial.apply(tried.year(), tried.used());
        return tried.toBuilder().used(claim.used()).saving(claim.saving()).build();
    }
}
