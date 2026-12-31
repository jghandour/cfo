package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import java.time.Year;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The statements of estimated income each person's request filed for a payment period (OAS Act s. 14(2) to (6)) and
 * the province's own for it (ProvincialGisSupplement.statement, by the payment period), kept from the half they were chosen in to the period's other half,
 * which the projection asks in the next calendar year: a statement is one for the period (s. 14(1), "in respect of a
 * current payment period"). With them, the request each month of the first half was asked with, so a statement filed
 * in the second half can be worked back to the first's months. One a projection.
 */
final class StatementsFiled {

    private final Map<Whose, Filed> filed = new HashMap<>();
    private final Map<Whose, Map<YearMonth, GisRequest>> asked = new HashMap<>();

    /**
     * What the applicant's request filed for the period, if it has chosen: the applicant's own statements whoever their
     * spouse, the spouse's only while it is the same spouse (a statement is its filer's).
     */
    Optional<Filed> find(PersonId applicant, @Nullable PersonId spouse, BenefitYear period) {
        return Optional.ofNullable(filed.get(whose(applicant, null, period))).map(f -> f.withSpouse(spouse));
    }

    void file(PersonId applicant, BenefitYear period, Filed filing) {
        filed.put(whose(applicant, null, period), filing);
    }

    /**
     * Forgets the periods whose later half ended before the year: a calendar year asks only the period that ends in
     * it and the one that starts in it.
     */
    void forgetBefore(Year year) {
        filed.keySet().removeIf(w -> w.period().startYear().isBefore(year.minusYears(1)));
        asked.keySet().removeIf(w -> w.period().startYear().isBefore(year.minusYears(1)));
    }

    /** The request the month was asked with, before any statement was filed in it. */
    void asked(PersonId applicant, @Nullable PersonId spouse, YearMonth month, GisRequest request) {
        asked.computeIfAbsent(whose(applicant, spouse, BenefitYear.of(month)), _ -> new LinkedHashMap<>())
                .put(month, request);
    }

    /** Each month of the period asked so far, with the request it was asked with. */
    Map<YearMonth, GisRequest> asked(PersonId applicant, @Nullable PersonId spouse, BenefitYear period) {
        return Map.copyOf(asked.getOrDefault(whose(applicant, spouse, period), Map.of()));
    }

    private static Whose whose(PersonId applicant, @Nullable PersonId spouse, BenefitYear period) {
        return Whose.builder()
                .applicant(applicant)
                .spouse(spouse)
                .period(period)
                .build();
    }

    @Builder(toBuilder = true)
    private record Whose(PersonId applicant, @Nullable PersonId spouse, BenefitYear period) {
        Whose {
            requireNonNull(applicant);
            requireNonNull(period);
        }
    }

    /**
     * A request's filing for a period: the half it was chosen in, the statements filed there ({@code first}), and
     * where a later event's statement supersedes one of them from its month in that half, the statements in effect
     * from then ({@code then}, from {@code thenFrom}).
     */
    @Builder(toBuilder = true)
    record Filed(
            YearMonth half,
            @Nullable PersonId spouse,
            Statements first,
            @Nullable YearMonth thenFrom,
            @Nullable Statements then) {
        Filed {
            requireNonNull(half);
            requireNonNull(first);
        }

        /** As filed with that spouse: the spouse's statements dropped where it isn't the one they were filed by. */
        Filed withSpouse(@Nullable PersonId other) {
            if (Objects.equals(spouse, other)) {
                return this;
            }
            return toBuilder()
                    .spouse(other)
                    .first(first.withoutSpouses())
                    .then(then == null ? null : then.withoutSpouses())
                    .build();
        }

        /** The statements in effect in the month. */
        Statements inEffect(YearMonth month) {
            return then != null && thenFrom != null && !month.isBefore(thenFrom) ? then : first;
        }

        /** The statements in effect at the half's end, as the period's next half takes them. */
        Statements atEnd() {
            return then == null ? first : then;
        }
    }

    /**
     * The OAS Act statements of the applicant and the spouse, and the events of their statements with the province
     * (none: not filed), whose figures each month asked fills again.
     */
    @Builder(toBuilder = true)
    record Statements(
            GisRequest.@Nullable EstimatedIncome own,
            GisRequest.@Nullable EstimatedIncome theirs,
            EstimatedIncomes.@Nullable ProvincialEvent ownEvent,
            EstimatedIncomes.@Nullable ProvincialEvent theirEvent) {
        static final Statements NONE = Statements.builder().build();

        /**
         * What the period's earlier half filed, with the statements this half adds where it filed none: a half the GIS
         * pays nothing in tries no statement with the province, which leaves a filed one standing.
         */
        Statements keeping(Statements added) {
            return keeping(this, added);
        }

        /** Each statement this has, as {@code standing} has it; each it lacks, {@code added}'s. */
        Statements keeping(Statements standing, Statements added) {
            return Statements.builder()
                    .own(own == null ? added.own() : standing.own())
                    .theirs(theirs == null ? added.theirs() : standing.theirs())
                    .ownEvent(ownEvent == null ? added.ownEvent() : standing.ownEvent())
                    .theirEvent(theirEvent == null ? added.theirEvent() : standing.theirEvent())
                    .build();
        }

        Statements withoutSpouses() {
            return toBuilder().theirs(null).theirEvent(null).build();
        }
    }

    Snapshot snapshot() {
        return new Snapshot(new HashMap<>(filed), copyAsked(asked));
    }

    void restore(Snapshot snapshot) {
        filed.clear();
        filed.putAll(snapshot.filed);
        asked.clear();
        asked.putAll(copyAsked(snapshot.asked));
    }

    private static Map<Whose, Map<YearMonth, GisRequest>> copyAsked(Map<Whose, Map<YearMonth, GisRequest>> source) {
        var copy = new HashMap<Whose, Map<YearMonth, GisRequest>>(source.size());
        source.forEach((whose, byMonth) -> copy.put(whose, new LinkedHashMap<>(byMonth)));
        return copy;
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Snapshot {
        private final Map<Whose, Filed> filed;
        private final Map<Whose, Map<YearMonth, GisRequest>> asked;
    }
}
