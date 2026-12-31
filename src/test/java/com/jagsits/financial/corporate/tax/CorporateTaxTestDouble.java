package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.OptimizingCalculator.Optimized;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * Plain-Java Layer 2 test double for {@link CorporateTaxCalculator}: records every filing request and dispatches to
 * programmable handlers or an optional delegate (such as {@link CorporateTaxTestUtils#calculator()}).
 */
public final class CorporateTaxTestDouble implements CorporateTaxCalculator {

    @lombok.Builder(toBuilder = true)
    public record TriedCall(CorporateTaxRequest request, Set<CorporationId> tried) {

        public TriedCall {
            requireNonNull(request);
            tried = Set.copyOf(tried);
        }
    }

    private final @Nullable CorporateTaxCalculator delegate;
    private final @Nullable Function<CorporateTaxRequest, Optimized<CorporateTaxRequest, CorporateTaxResponse>>
            optimizedHandler;
    private final @Nullable BiFunction<CorporateTaxRequest, Set<CorporationId>, CorporateTaxResponse> triedHandler;
    private final @Nullable Function<Elected<CorporateTaxRequest>, CorporateTaxResponse> calculateElectedHandler;
    private final @Nullable Function<Year, TablesUsed> tablesUsedHandler;

    private final List<CorporateTaxRequest> optimizedRequests = new CopyOnWriteArrayList<>();
    private final List<TriedCall> triedCalls = new CopyOnWriteArrayList<>();
    private final List<Elected<CorporateTaxRequest>> electedRequests = new CopyOnWriteArrayList<>();
    private final List<CorporateTaxRequest> allRequests = new CopyOnWriteArrayList<>();

    private CorporateTaxTestDouble(Builder builder) {
        this.delegate = builder.delegate;
        this.optimizedHandler = builder.optimizedHandler;
        this.triedHandler = builder.triedHandler;
        this.calculateElectedHandler = builder.calculateElectedHandler;
        this.tablesUsedHandler = builder.tablesUsedHandler;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static CorporateTaxTestDouble create() {
        return builder().build();
    }

    public static CorporateTaxTestDouble delegating(CorporateTaxCalculator delegate) {
        return builder().delegate(requireNonNull(delegate)).build();
    }

    public static CorporateTaxTestDouble delegatingToTestCorporateTax() {
        return delegating(CorporateTaxTestUtils.calculator());
    }

    @Override
    public Optimized<CorporateTaxRequest, CorporateTaxResponse> optimized(CorporateTaxRequest request) {
        optimizedRequests.add(request);
        allRequests.add(request);
        if (optimizedHandler != null) {
            return optimizedHandler.apply(request);
        }
        if (delegate != null) {
            return delegate.optimized(request);
        }
        if (calculateElectedHandler != null) {
            var elected = Elected.of(request, List.of());
            return Optimized.<CorporateTaxRequest, CorporateTaxResponse>builder()
                    .request(elected)
                    .result(calculateElectedHandler.apply(elected))
                    .elections(List.of())
                    .build();
        }
        throw new UnsupportedOperationException("No CorporateTaxCalculator handler configured for optimized");
    }

    @Override
    public CorporateTaxResponse tried(CorporateTaxRequest request, Set<CorporationId> tried) {
        triedCalls.add(TriedCall.builder().request(request).tried(tried).build());
        allRequests.add(request);
        if (triedHandler != null) {
            return triedHandler.apply(request, tried);
        }
        if (delegate != null) {
            return delegate.tried(request, tried);
        }
        if (optimizedHandler != null) {
            return optimizedHandler.apply(request).result();
        }
        if (calculateElectedHandler != null) {
            return calculateElectedHandler.apply(Elected.of(request, List.of()));
        }
        throw new UnsupportedOperationException("No CorporateTaxCalculator handler configured for tried");
    }

    @Override
    public CorporateTaxResponse calculate(Elected<CorporateTaxRequest> request) {
        electedRequests.add(request);
        allRequests.add(request.request());
        if (calculateElectedHandler != null) {
            return calculateElectedHandler.apply(request);
        }
        if (delegate != null) {
            return delegate.calculate(request);
        }
        if (optimizedHandler != null) {
            return optimizedHandler.apply(request.request()).result();
        }
        throw new UnsupportedOperationException("No CorporateTaxCalculator handler configured for calculate(Elected)");
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        if (tablesUsedHandler != null) {
            return tablesUsedHandler.apply(year);
        }
        if (delegate != null) {
            return delegate.tablesUsed(year);
        }
        return TablesUsed.NONE;
    }

    public List<CorporateTaxRequest> optimizedRequests() {
        return List.copyOf(optimizedRequests);
    }

    public List<TriedCall> triedCalls() {
        return List.copyOf(triedCalls);
    }

    public List<Elected<CorporateTaxRequest>> electedRequests() {
        return List.copyOf(electedRequests);
    }

    public List<CorporateTaxRequest> allRequests() {
        return List.copyOf(allRequests);
    }

    public void clearRecorded() {
        optimizedRequests.clear();
        triedCalls.clear();
        electedRequests.clear();
        allRequests.clear();
    }

    public static final class Builder {

        private @Nullable CorporateTaxCalculator delegate;
        private @Nullable Function<CorporateTaxRequest, Optimized<CorporateTaxRequest, CorporateTaxResponse>>
                optimizedHandler;
        private @Nullable BiFunction<CorporateTaxRequest, Set<CorporationId>, CorporateTaxResponse> triedHandler;
        private @Nullable Function<Elected<CorporateTaxRequest>, CorporateTaxResponse> calculateElectedHandler;
        private @Nullable Function<Year, TablesUsed> tablesUsedHandler;

        private Builder() {}

        public Builder delegate(CorporateTaxCalculator delegate) {
            this.delegate = requireNonNull(delegate);
            return this;
        }

        public Builder delegateToTestCorporateTax() {
            return delegate(CorporateTaxTestUtils.calculator());
        }

        public Builder onOptimized(
                Function<CorporateTaxRequest, Optimized<CorporateTaxRequest, CorporateTaxResponse>> handler) {
            this.optimizedHandler = requireNonNull(handler);
            return this;
        }

        public Builder onTried(BiFunction<CorporateTaxRequest, Set<CorporationId>, CorporateTaxResponse> handler) {
            this.triedHandler = requireNonNull(handler);
            return this;
        }

        public Builder onCalculateElected(Function<Elected<CorporateTaxRequest>, CorporateTaxResponse> handler) {
            this.calculateElectedHandler = requireNonNull(handler);
            return this;
        }

        public Builder onTablesUsed(Function<Year, TablesUsed> handler) {
            this.tablesUsedHandler = requireNonNull(handler);
            return this;
        }

        public CorporateTaxTestDouble build() {
            return new CorporateTaxTestDouble(this);
        }
    }
}
