package com.jagsits.financial.planning.projection;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.Normalized;
import com.jagsits.financial.planning.corporation.projector.CorporateCaches;
import com.jagsits.financial.planning.projection.trust.TrustRoundState;
import java.time.Year;
import java.util.Map;
import java.util.function.Supplier;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.util.function.SingletonSupplier;

/**
 * What runs of a plan share before their years run, kept by whoever makes the runs, for as long as they make them: a
 * search's runs of one plan with other decisions taken each year (a pension split share, a dividend type) prepare it
 * once. {@link #NONE} keeps nothing, so a projection on its own leaves nothing behind.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
public final class PreparedPlans {

    public static final PreparedPlans NONE = new PreparedPlans(false);
    /**
     * Plans kept by a search: the benchmark searches keep up to 14, and each
     * holds a whole plan's years, so a few times that.
     */
    private static final int LIMIT = 64;

    private final boolean kept;
    /** Whether an optimization over this plan varies pension splitting, so the base run shares its prefix. */
    private volatile boolean pensionSplitVaried;
    /** Earliest CPP/OAS divergence year across an optimization's pension start-age variables, if any. */
    private volatile @Nullable Year pensionCalendarCut;
    /** Earliest retirement-date divergence year across an optimization's retirement-date variables, if any. */
    private volatile @Nullable Year retirementCalendarCut;
    /**
     * By the plan (the request instance: a variant of a plan is a new one), life expectancies, market and calendar's
     * answers. Each made once, outside the cache's lock (preparing a plan is long).
     */
    private final Cache<PreparedKey, SingletonSupplier<PreparedPlan>> preparedCache =
            Caffeine.newBuilder().maximumSize(LIMIT).build();
    /**
     * Market-independent preparation (events, associations, debts, life insurance, TOSI): shared across every market
     * and historical stress run of the same plan, life expectancies and calendar answers.
     */
    private final Cache<BaseKey, SingletonSupplier<DefaultPlanProjection.PlanBase>> baseCache =
            Caffeine.newBuilder().maximumSize(LIMIT).build();
    /**
     * By the plan's request instance and life expectancies: the calendar's answers don't change it, so runs of one plan
     * with other answers share it.
     */
    private final Cache<NormalizedKey, SingletonSupplier<Normalized<ProjectionRequest>>> normalizedCache =
            Caffeine.newBuilder().maximumSize(LIMIT).build();
    /**
     * Reusable year-end prefix snapshots (with their settled {@link PaymentRounds.Left} state) shared across stress
     * and optimization runs whose inputs match {@code Markets.ASSUMED} before {@code cutYear}.
     */
    private final Cache<PrefixKey, SingletonSupplier<CachedPrefix>> prefixCache =
            Caffeine.newBuilder().maximumSize(LIMIT).build();

    @Builder(toBuilder = true)
    record SettledPrefix(YearRunner.PrefixSnapshot snapshot, PaymentRounds.Left left) {}

    /**
     * Shared personal-tax returns cache across stress and optimization runs of the same plan with matching inflation,
     * calendar, life expectancies, and law changes.
     */
    private final Cache<ReturnsCacheKey, HouseholdTax.ReturnsCache> returnsCache =
            Caffeine.newBuilder().maximumSize(LIMIT).build();
    /**
     * Shared corporate tax and instalment caches across stress and optimization runs: every
     * {@code CorporateTaxRequest} is a pure value key carrying its own year, inflation, prices and law changes.
     */
    private volatile @Nullable CorporateCaches corporateCache;

    private static final int SHARED_RETURNS_LIMIT = 16_384;

    public static PreparedPlans shared() {
        return new PreparedPlans(true);
    }

    int prefixSnapshotCount() {
        return prefixCache.asMap().size();
    }

    boolean isShared() {
        return kept;
    }

    public void markPensionSplitVaried() {
        if (kept) {
            this.pensionSplitVaried = true;
        }
    }

    boolean isPensionSplitVaried() {
        return pensionSplitVaried;
    }

    public void markPensionCalendarCut(Year earliestYear) {
        if (kept) {
            synchronized (this) {
                if (pensionCalendarCut == null || earliestYear.isBefore(pensionCalendarCut)) {
                    pensionCalendarCut = earliestYear;
                }
            }
        }
    }

    @Nullable
    Year pensionCalendarCut() {
        return pensionCalendarCut;
    }

    public void markRetirementCalendarCut(Year earliestYear) {
        if (kept) {
            synchronized (this) {
                if (retirementCalendarCut == null || earliestYear.isBefore(retirementCalendarCut)) {
                    retirementCalendarCut = earliestYear;
                }
            }
        }
    }

    @Nullable
    Year retirementCalendarCut() {
        return retirementCalendarCut;
    }

    /**
     * Shares a settled pre-divergence prefix snapshot across runs of the same plan.
     */
    @Nullable
    SettledPrefix prefixSnapshot(
            ProjectionRequest request,
            RunInputs inputs,
            TrustRoundState ranWith,
            Year cutYear,
            Supplier<@Nullable SettledPrefix> compute) {
        if (!kept) {
            return null;
        }
        return prefixCache
                .get(
                        PrefixKey.builder()
                                .request(request)
                                .lifeExpectancies(inputs.lifeExpectancies())
                                .decisions(inputs.decisions())
                                .lawChanges(inputs.lawChanges())
                                .estateObjective(inputs.estateObjective())
                                .ranWith(ranWith)
                                .cutYear(cutYear)
                                .build(),
                        _ -> SingletonSupplier.of(() ->
                                CachedPrefix.builder().settled(compute.get()).build()))
                .obtain()
                .settled();
    }

    HouseholdTax.ReturnsCache returnsCache(ProjectionRequest request, RunInputs inputs) {
        if (!kept) {
            return new HouseholdTax.ReturnsCache();
        }
        return returnsCache.get(
                ReturnsCacheKey.builder()
                        .request(request)
                        .lifeExpectancies(inputs.lifeExpectancies())
                        .inflationKey(inputs.market().inflationKey())
                        .calendar(inputs.decisions().calendar())
                        .lawChanges(inputs.lawChanges())
                        .build(),
                _ -> new HouseholdTax.ReturnsCache(SHARED_RETURNS_LIMIT));
    }

    CorporateCaches corporateCaches(Supplier<CorporateCaches> create) {
        if (!kept) {
            return create.get();
        }
        var existing = corporateCache;
        if (existing != null) {
            return existing;
        }
        synchronized (this) {
            if (corporateCache == null) {
                corporateCache = create.get();
            }
            return corporateCache;
        }
    }

    Normalized<ProjectionRequest> normalized(
            ProjectionRequest request, RunInputs inputs, Supplier<Normalized<ProjectionRequest>> normalize) {
        if (!kept) {
            return normalize.get();
        }
        return normalizedCache
                .get(
                        NormalizedKey.builder()
                                .request(request)
                                .lifeExpectancies(inputs.lifeExpectancies())
                                .build(),
                        _ -> SingletonSupplier.of(normalize))
                .obtain();
    }

    DefaultPlanProjection.PlanBase base(
            ProjectionRequest request, RunInputs inputs, Supplier<DefaultPlanProjection.PlanBase> build) {
        if (!kept) {
            return build.get();
        }
        return baseCache
                .get(
                        BaseKey.builder()
                                .request(request)
                                .lifeExpectancies(inputs.lifeExpectancies())
                                .calendar(inputs.decisions().calendar())
                                .build(),
                        _ -> SingletonSupplier.of(build))
                .obtain();
    }

    PreparedPlan prepared(ProjectionRequest request, RunInputs inputs, Supplier<PreparedPlan> prepare) {
        if (!kept) {
            return prepare.get();
        }
        return preparedCache
                .get(
                        PreparedKey.builder()
                                .request(request)
                                .lifeExpectancies(inputs.lifeExpectancies())
                                .inflationKey(inputs.market().inflationKey())
                                .calendar(inputs.decisions().calendar())
                                .build(),
                        _ -> SingletonSupplier.of(prepare))
                .obtain();
    }

    /**
     * A plan by identity (a request is a new instance for every variant), its inflation sequence, life expectancies
     * and the calendar's answers by value: runs differing only in investment excess returns share preparation.
     */
    @Builder(toBuilder = true)
    private record PreparedKey(
            ProjectionRequest request,
            Map<PersonId, Integer> lifeExpectancies,
            Object inflationKey,
            Decisions.Calendar calendar) {

        PreparedKey {
            lifeExpectancies = Maps.copyOf(lifeExpectancies);
        }

        @Override
        // Identity is the key: an equal request in another instance is another plan to prepare.
        @SuppressWarnings("ReferenceEquality")
        public boolean equals(Object o) {
            return o instanceof PreparedKey(var otherRequest, var otherLives, var otherInflation, var otherCalendar)
                    && request == otherRequest
                    && inflationKey.equals(otherInflation)
                    && lifeExpectancies.equals(otherLives)
                    && calendar.equals(otherCalendar);
        }

        @Override
        public int hashCode() {
            return 31
                            * (31 * (31 * System.identityHashCode(request) + inflationKey.hashCode())
                                    + lifeExpectancies.hashCode())
                    + calendar.hashCode();
        }
    }

    @Builder(toBuilder = true)
    private record BaseKey(
            ProjectionRequest request, Map<PersonId, Integer> lifeExpectancies, Decisions.Calendar calendar) {

        BaseKey {
            lifeExpectancies = Maps.copyOf(lifeExpectancies);
        }

        @Override
        // Identity is the key: an equal request in another instance is another plan to prepare.
        @SuppressWarnings("ReferenceEquality")
        public boolean equals(Object o) {
            return o instanceof BaseKey(var otherRequest, var otherLives, var otherCalendar)
                    && request == otherRequest
                    && lifeExpectancies.equals(otherLives)
                    && calendar.equals(otherCalendar);
        }

        @Override
        public int hashCode() {
            return 31 * (31 * System.identityHashCode(request) + lifeExpectancies.hashCode()) + calendar.hashCode();
        }
    }

    @Builder(toBuilder = true)
    private record NormalizedKey(ProjectionRequest request, Map<PersonId, Integer> lifeExpectancies) {

        NormalizedKey {
            lifeExpectancies = Maps.copyOf(lifeExpectancies);
        }

        @Override
        // Identity is the key: an equal request in another instance is another plan to normalize.
        @SuppressWarnings("ReferenceEquality")
        public boolean equals(Object o) {
            return o instanceof NormalizedKey(var otherRequest, var otherLives)
                    && request == otherRequest
                    && lifeExpectancies.equals(otherLives);
        }

        @Override
        public int hashCode() {
            return 31 * System.identityHashCode(request) + lifeExpectancies.hashCode();
        }
    }

    @Builder(toBuilder = true)
    private record ReturnsCacheKey(
            ProjectionRequest request,
            Map<PersonId, Integer> lifeExpectancies,
            Object inflationKey,
            Decisions.Calendar calendar,
            LawChanges lawChanges) {

        ReturnsCacheKey {
            lifeExpectancies = Maps.copyOf(lifeExpectancies);
        }

        @Override
        @SuppressWarnings("ReferenceEquality")
        public boolean equals(Object o) {
            return o
                            instanceof
                            ReturnsCacheKey(
                                    var otherRequest,
                                    var otherLives,
                                    var otherInflation,
                                    var otherCalendar,
                                    var otherLaw)
                    && request == otherRequest
                    && inflationKey.equals(otherInflation)
                    && lifeExpectancies.equals(otherLives)
                    && calendar.equals(otherCalendar)
                    && lawChanges.equals(otherLaw);
        }

        @Override
        public int hashCode() {
            int h = System.identityHashCode(request);
            h = 31 * h + inflationKey.hashCode();
            h = 31 * h + lifeExpectancies.hashCode();
            h = 31 * h + calendar.hashCode();
            return 31 * h + lawChanges.hashCode();
        }
    }

    @Builder(toBuilder = true)
    private record CachedPrefix(@Nullable SettledPrefix settled) {}

    @Builder(toBuilder = true)
    private record PrefixKey(
            ProjectionRequest request,
            Map<PersonId, Integer> lifeExpectancies,
            Decisions decisions,
            LawChanges lawChanges,
            RunInputs.EstateObjective estateObjective,
            TrustRoundState ranWith,
            Year cutYear) {

        PrefixKey {
            lifeExpectancies = Maps.copyOf(lifeExpectancies);
        }

        @Override
        // Identity is the key: an equal request in another instance is another plan.
        @SuppressWarnings("ReferenceEquality")
        public boolean equals(Object o) {
            return o
                            instanceof
                            PrefixKey(
                                    var otherRequest,
                                    var otherLives,
                                    var otherDecisions,
                                    var otherLaw,
                                    var otherEstate,
                                    var otherRanWith,
                                    var otherCut)
                    && request == otherRequest
                    && lifeExpectancies.equals(otherLives)
                    && decisions.equals(otherDecisions)
                    && lawChanges.equals(otherLaw)
                    && estateObjective.equals(otherEstate)
                    && ranWith.equals(otherRanWith)
                    && cutYear.equals(otherCut);
        }

        @Override
        public int hashCode() {
            int h = System.identityHashCode(request);
            h = 31 * h + lifeExpectancies.hashCode();
            h = 31 * h + decisions.hashCode();
            h = 31 * h + lawChanges.hashCode();
            h = 31 * h + estateObjective.hashCode();
            h = 31 * h + ranWith.hashCode();
            return 31 * h + cutYear.hashCode();
        }
    }
}
