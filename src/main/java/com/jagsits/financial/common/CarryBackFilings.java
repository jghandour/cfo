package com.jagsits.financial.common;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableNavigableMap;
import static java.util.Collections.unmodifiableSet;

import com.jagsits.financial.common.validation.InvalidRequestException;
import java.time.Year;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * One run's filings of a request's preceding years, reassessed for the losses its year carries back (ITA s.
 * 111(1)(a), (b), s. 152(6)(c)), a person's, whose taxation years are calendar years (s. 249(1); a corporation's,
 * which two may end in one calendar year, are {@code corporate.tax.PrecedingFilings}'): each year as last assessed, and each filing of
 * it worked once, by what is added to it (the cache is keyed by {@code K}, which each calculator makes of what it adds
 * to the year: the request it files is a function of it).
 *
 * @param <Q> a preceding year's request
 * @param <K> what a filing of a year adds to it, the year included
 * @param <R> a year's response
 */
public final class CarryBackFilings<Q extends CarryBackFilings.Filing<Q>, K, R> {

    /** A preceding year's request: its year, and the stress case's law changes it reads. */
    public interface Filing<Q> {
        Year getYear();

        LawChanges getLawChanges();

        Q withLawChanges(LawChanges lawChanges);
    }

    private final TreeMap<TaxYear, Q> asAssessed = new TreeMap<>();
    private final Map<TaxYear, Integer> indices = new HashMap<>();
    private final Function<Q, R> filer;
    private final Map<K, R> filedCache = new HashMap<>();

    /**
     * @param precedingYears the loss year's request's, in its order
     * @param lawChanges the loss year's, which a preceding year that gives none reads
     * @param adjusted what the calculator makes of each year as last assessed besides
     * @param filer files a preceding year as its request is
     */
    public CarryBackFilings(
            List<Q> precedingYears, LawChanges lawChanges, UnaryOperator<Q> adjusted, Function<Q, R> filer) {
        this.filer = filer;
        for (int i = 0; i < precedingYears.size(); i++) {
            var year = precedingYears.get(i);
            var effective = year.getLawChanges().equals(LawChanges.NONE) ? year.withLawChanges(lawChanges) : year;
            var taxYear = TaxYear.calendar(year.getYear());
            asAssessed.put(taxYear, adjusted.apply(effective));
            indices.put(taxYear, i);
        }
    }

    public boolean isEmpty() {
        return asAssessed.isEmpty();
    }

    /** The preceding years as last assessed, oldest first. */
    public NavigableMap<TaxYear, Q> asAssessed() {
        return unmodifiableNavigableMap(asAssessed);
    }

    public Optional<Q> find(Year year) {
        return Optional.ofNullable(asAssessed.get(TaxYear.calendar(year)));
    }

    public Q get(Year year) {
        return getRequired(asAssessed, TaxYear.calendar(year));
    }

    /**
     * The preceding years a carry-back to {@code first} reworks, oldest first: it, and each later one filed through
     * the year before the loss year, whose figures read what the one before it carries on (s. 152(6)(c): the year the
     * loss goes to reassessed, and each later one with the balances it leaves).
     */
    public Set<TaxYear> reworkedFrom(TaxYear first) {
        return unmodifiableSet(asAssessed.tailMap(first, true).keySet());
    }

    /**
     * What a reworked year passes on, by owner: each owner's change as the year reworked leaves it ({@code changes},
     * none where nil) for those who filed in it ({@code filers}), and as it came in for the others, who pass over it.
     */
    public static <I, C> Map<I, C> passedOn(Map<I, C> carried, Collection<I> filers, Map<I, C> changes) {
        var next = new LinkedHashMap<>(carried);
        filers.forEach(next::remove);
        next.putAll(changes);
        return next;
    }

    /**
     * What of the changes passed on ({@code carried}, by owner) a year reads: those of its own filers ({@code
     * filers}), the later preceding year's or the loss year's, in their order (s. 152(6)(c): each with the balances
     * the years before it leave).
     */
    public static <I, C> Map<I, C> reaching(Map<I, C> carried, Collection<I> filers) {
        var reached = new LinkedHashMap<I, C>();
        filers.forEach(id -> {
            var change = carried.get(id);
            if (change != null) {
                reached.put(id, change);
            }
        });
        return reached;
    }

    /**
     * The year filed with what {@code key} adds to it, once: {@code request} is the request it files, built only the
     * first time. A filing's refusals are the preceding year's, prefixed as the loss year's request names it.
     */
    public R filed(Year year, K key, Supplier<Q> request) {
        var known = filedCache.get(key);
        if (known != null) {
            return known;
        }
        R filed;
        try {
            filed = filer.apply(request.get());
        } catch (InvalidRequestException e) {
            String prefix = "precedingYears[" + getRequired(indices, TaxYear.calendar(year)) + "].";
            throw new InvalidRequestException(e.getErrors().stream()
                    .map(error -> error.withField(prefix + error.field()))
                    .toList());
        }
        filedCache.put(key, filed);
        return filed;
    }
}
