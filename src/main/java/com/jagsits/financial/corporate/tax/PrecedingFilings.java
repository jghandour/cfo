package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Collections.unmodifiableSet;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.time.LocalDate;
import java.time.Year;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.Builder;

/**
 * One run's filings of a corporate tax request's preceding years, reassessed for the losses its year carries back (ITA
 * s. 111(1)(a), (b), s. 186(1)(d), s. 152(6)(c)): each entry as last assessed, and each filing of it worked once, by what
 * is added to it ({@code K}). An entry is identified by its corporations' own taxation years ({@link Entry}), not by its
 * calendar year alone: a corporation's three preceding taxation years may end two in one calendar year (a short year),
 * each in an entry of its own. A person's preceding years are calendar years (s. 249(1)), {@code
 * common.CarryBackFilings}'.
 *
 * @param <K> what a filing of an entry adds to it, the entry included
 */
final class PrecedingFilings<K> {

    /**
     * An entry of {@code precedingYears}: its calendar year and its place in the request; ordered by calendar year, then
     * the later place first, as the request gives each corporation's years latest first (ValidPrecedingYears refuses
     * one that doesn't), so a corporation's entries come in the order of its taxation years.
     */
    @Builder(toBuilder = true)
    record Entry(Year year, int index) implements Comparable<Entry> {

        private static final Comparator<Entry> ORDER = Comparator.comparing(Entry::year)
                .thenComparing(Comparator.comparingInt(Entry::index).reversed());

        Entry {
            requireNonNull(year);
        }

        /** The entry at {@code index}, its year given. */
        static Entry of(CorporateTaxRequest entry, int index) {
            return Entry.builder().year(entry.getYear()).index(index).build();
        }

        @Override
        public int compareTo(Entry other) {
            return ORDER.compare(this, other);
        }
    }

    private final TreeMap<Entry, CorporateTaxRequest> asAssessed = new TreeMap<>();
    private final Map<CorporationId, Map<LocalDate, Entry>> byYearEnd = new HashMap<>();
    private final Function<CorporateTaxRequest, CorporateTaxResponse> filer;
    private final Map<K, CorporateTaxResponse> filedCache = new HashMap<>();

    /**
     * @param precedingYears the loss year's request's, in its order
     * @param lawChanges     the loss year's, which an entry that gives none reads
     * @param filer          files an entry as its request is
     */
    PrecedingFilings(
            List<CorporateTaxRequest> precedingYears,
            LawChanges lawChanges,
            Function<CorporateTaxRequest, CorporateTaxResponse> filer) {
        this.filer = filer;
        for (int i = 0; i < precedingYears.size(); i++) {
            var request = precedingYears.get(i);
            var entry = Entry.of(request, i);
            asAssessed.put(
                    entry,
                    request.getLawChanges().equals(LawChanges.NONE) ? request.withLawChanges(lawChanges) : request);
            for (var c : request.getCorporations()) {
                byYearEnd
                        .computeIfAbsent(c.getId(), _ -> new HashMap<>())
                        .put(c.taxYear(request.getYear()).end(), entry);
            }
        }
    }

    boolean isEmpty() {
        return asAssessed.isEmpty();
    }

    /** The entries as last assessed, oldest first. */
    Map<Entry, CorporateTaxRequest> asAssessed() {
        return unmodifiableMap(asAssessed);
    }

    CorporateTaxRequest get(Entry entry) {
        return getRequired(asAssessed, entry);
    }

    /** The entry holding {@code id}'s taxation year ending on {@code end}: none where no entry files it. */
    Optional<Entry> holding(CorporationId id, LocalDate end) {
        return Optional.ofNullable(byYearEnd.getOrDefault(id, Map.of()).get(end));
    }

    /** The last day of {@code id}'s taxation year {@code entry} files. */
    LocalDate yearEnd(Entry entry, CorporationId id) {
        return getRequired(asAssessed, entry).getCorporations().stream()
                .filter(c -> c.getId().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(id + " files no year in " + entry))
                .taxYear(entry.year())
                .end();
    }

    /**
     * The entries a carry-back to {@code first} reworks, oldest first: it, and each later one, whose figures read what
     * the one before it carries on (s. 152(6)(c)).
     */
    Set<Entry> reworkedFrom(Entry first) {
        return unmodifiableSet(asAssessed.tailMap(first, true).keySet());
    }

    /** The entries after {@code earlier}, oldest first: those a rework of it passes its changes on to. */
    Set<Entry> after(Entry earlier) {
        return unmodifiableSet(asAssessed.tailMap(earlier, false).keySet());
    }

    /**
     * The entry filed with what {@code key} adds to it, once: {@code request} is the request it files, built only the
     * first time. A filing's refusals are the entry's, prefixed as the loss year's request names it.
     */
    CorporateTaxResponse filed(Entry entry, K key, Supplier<CorporateTaxRequest> request) {
        var known = filedCache.get(key);
        if (known != null) {
            return known;
        }
        CorporateTaxResponse filed;
        try {
            filed = filer.apply(request.get());
        } catch (InvalidRequestException e) {
            String prefix = "precedingYears[" + entry.index() + "].";
            throw new InvalidRequestException(e.getErrors().stream()
                    .map(error -> error.withField(prefix + error.field()))
                    .toList());
        }
        filedCache.put(key, filed);
        return filed;
    }
}
