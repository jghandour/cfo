package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.OptimizingCalculator.Optimized;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * Plain-Java Layer 2 test double for {@link PersonalTaxCalculator}: records every filing request and dispatches to
 * programmable handlers or an optional delegate (such as {@link PersonalTaxEngineTestUtils#calculator()}).
 */
public final class PersonalTaxTestDouble implements PersonalTaxCalculator {

    @FunctionalInterface
    public interface MarginalRatesHandler {
        MarginalRates apply(Year year, Province province, int age);
    }

    @lombok.Builder(toBuilder = true)
    public record EstateGiftsCall(PersonalTaxRequest request, Map<PersonId, Money> estateGiftsClaimedByEstate) {

        public EstateGiftsCall {
            requireNonNull(request);
            estateGiftsClaimedByEstate = Map.copyOf(estateGiftsClaimedByEstate);
        }
    }

    private final @Nullable PersonalTaxCalculator delegate;
    private final @Nullable Function<PersonalTaxRequest, PersonalTaxResponse> calculateHandler;
    private final @Nullable Function<PersonalTaxRequest, Optimized<PersonalTaxRequest, PersonalTaxResponse>>
            optimizedHandler;
    private final @Nullable BiFunction<
                    PersonalTaxRequest, Map<PersonId, Money>, Optimized<PersonalTaxRequest, PersonalTaxResponse>>
            optimizedWithEstateGiftsHandler;
    private final @Nullable Function<PersonalTaxRequest, OptimizedAndGiven> optimizedAndGivenHandler;
    private final @Nullable BiFunction<PersonalTaxRequest, Map<PersonId, Money>, OptimizedAndGiven>
            optimizedAndGivenWithEstateGiftsHandler;
    private final @Nullable Function<Elected<PersonalTaxRequest>, PersonalTaxResponse> calculateElectedHandler;
    private final @Nullable BiFunction<Province, Province, Money> pensionSplitMarginHandler;
    private final @Nullable Function<Province, ProvincialSolverBounds> solverBoundsHandler;
    private final @Nullable MarginalRatesHandler marginalRatesHandler;
    private final @Nullable Function<Year, TablesUsed> tablesUsedHandler;

    private final List<PersonalTaxRequest> calculateRequests = new CopyOnWriteArrayList<>();
    private final List<PersonalTaxRequest> optimizedRequests = new CopyOnWriteArrayList<>();
    private final List<EstateGiftsCall> optimizedWithEstateGiftsCalls = new CopyOnWriteArrayList<>();
    private final List<PersonalTaxRequest> optimizedAndGivenRequests = new CopyOnWriteArrayList<>();
    private final List<EstateGiftsCall> optimizedAndGivenWithEstateGiftsCalls = new CopyOnWriteArrayList<>();
    private final List<Elected<PersonalTaxRequest>> electedRequests = new CopyOnWriteArrayList<>();
    private final List<PersonalTaxRequest> allRequests = new CopyOnWriteArrayList<>();

    private PersonalTaxTestDouble(Builder builder) {
        this.delegate = builder.delegate;
        this.calculateHandler = builder.calculateHandler;
        this.optimizedHandler = builder.optimizedHandler;
        this.optimizedWithEstateGiftsHandler = builder.optimizedWithEstateGiftsHandler;
        this.optimizedAndGivenHandler = builder.optimizedAndGivenHandler;
        this.optimizedAndGivenWithEstateGiftsHandler = builder.optimizedAndGivenWithEstateGiftsHandler;
        this.calculateElectedHandler = builder.calculateElectedHandler;
        this.pensionSplitMarginHandler = builder.pensionSplitMarginHandler;
        this.solverBoundsHandler = builder.solverBoundsHandler;
        this.marginalRatesHandler = builder.marginalRatesHandler;
        this.tablesUsedHandler = builder.tablesUsedHandler;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static PersonalTaxTestDouble create() {
        return builder().build();
    }

    public static PersonalTaxTestDouble delegating(PersonalTaxCalculator delegate) {
        return builder().delegate(requireNonNull(delegate)).build();
    }

    public static PersonalTaxTestDouble delegatingToTestEngine() {
        return delegating(PersonalTaxEngineTestUtils.calculator());
    }

    @Override
    public PersonalTaxResponse calculate(PersonalTaxRequest request) {
        calculateRequests.add(request);
        allRequests.add(request);
        if (calculateHandler != null) {
            return calculateHandler.apply(request);
        }
        if (delegate != null) {
            return delegate.calculate(request);
        }
        throw new UnsupportedOperationException("No PersonalTaxCalculator handler configured for calculate");
    }

    @Override
    public Optimized<PersonalTaxRequest, PersonalTaxResponse> optimized(PersonalTaxRequest request) {
        optimizedRequests.add(request);
        allRequests.add(request);
        if (optimizedHandler != null) {
            return optimizedHandler.apply(request);
        }
        if (delegate != null) {
            return delegate.optimized(request);
        }
        if (calculateHandler != null) {
            return wrapOptimized(request, calculateHandler.apply(request));
        }
        throw new UnsupportedOperationException("No PersonalTaxCalculator handler configured for optimized");
    }

    @Override
    public Optimized<PersonalTaxRequest, PersonalTaxResponse> optimized(
            PersonalTaxRequest request, Map<PersonId, Money> estateGiftsClaimedByEstate) {
        optimizedWithEstateGiftsCalls.add(EstateGiftsCall.builder()
                .request(request)
                .estateGiftsClaimedByEstate(estateGiftsClaimedByEstate)
                .build());
        allRequests.add(request);
        if (optimizedWithEstateGiftsHandler != null) {
            return optimizedWithEstateGiftsHandler.apply(request, estateGiftsClaimedByEstate);
        }
        if (delegate != null) {
            return delegate.optimized(request, estateGiftsClaimedByEstate);
        }
        if (optimizedHandler != null) {
            return optimizedHandler.apply(request);
        }
        if (calculateHandler != null) {
            return wrapOptimized(request, calculateHandler.apply(request));
        }
        throw new UnsupportedOperationException(
                "No PersonalTaxCalculator handler configured for optimized with estate gifts");
    }

    @Override
    public OptimizedAndGiven optimizedAndGiven(PersonalTaxRequest request) {
        optimizedAndGivenRequests.add(request);
        allRequests.add(request);
        if (optimizedAndGivenHandler != null) {
            return optimizedAndGivenHandler.apply(request);
        }
        if (delegate != null) {
            return delegate.optimizedAndGiven(request);
        }
        if (optimizedHandler != null) {
            return wrapOptimizedAndGiven(optimizedHandler.apply(request));
        }
        if (calculateHandler != null) {
            return wrapOptimizedAndGiven(wrapOptimized(request, calculateHandler.apply(request)));
        }
        throw new UnsupportedOperationException("No PersonalTaxCalculator handler configured for optimizedAndGiven");
    }

    @Override
    public OptimizedAndGiven optimizedAndGiven(
            PersonalTaxRequest request, Map<PersonId, Money> estateGiftsClaimedByEstate) {
        optimizedAndGivenWithEstateGiftsCalls.add(EstateGiftsCall.builder()
                .request(request)
                .estateGiftsClaimedByEstate(estateGiftsClaimedByEstate)
                .build());
        allRequests.add(request);
        if (optimizedAndGivenWithEstateGiftsHandler != null) {
            return optimizedAndGivenWithEstateGiftsHandler.apply(request, estateGiftsClaimedByEstate);
        }
        if (delegate != null) {
            return delegate.optimizedAndGiven(request, estateGiftsClaimedByEstate);
        }
        if (optimizedWithEstateGiftsHandler != null) {
            return wrapOptimizedAndGiven(optimizedWithEstateGiftsHandler.apply(request, estateGiftsClaimedByEstate));
        }
        if (optimizedHandler != null) {
            return wrapOptimizedAndGiven(optimizedHandler.apply(request));
        }
        if (calculateHandler != null) {
            return wrapOptimizedAndGiven(wrapOptimized(request, calculateHandler.apply(request)));
        }
        throw new UnsupportedOperationException(
                "No PersonalTaxCalculator handler configured for optimizedAndGiven with estate gifts");
    }

    @Override
    public Money pensionSplitMargin(Province giver, Province receiver) {
        if (pensionSplitMarginHandler != null) {
            return pensionSplitMarginHandler.apply(giver, receiver);
        }
        if (delegate != null) {
            return delegate.pensionSplitMargin(giver, receiver);
        }
        return Money.ZERO;
    }

    @Override
    public ProvincialSolverBounds solverBounds(Province province) {
        if (solverBoundsHandler != null) {
            return solverBoundsHandler.apply(province);
        }
        if (delegate != null) {
            return delegate.solverBounds(province);
        }
        return ProvincialSolverBounds.ZERO;
    }

    @Override
    public PersonalTaxResponse calculate(Elected<PersonalTaxRequest> request) {
        electedRequests.add(request);
        allRequests.add(request.request());
        if (calculateElectedHandler != null) {
            return calculateElectedHandler.apply(request);
        }
        if (delegate != null) {
            return delegate.calculate(request);
        }
        if (calculateHandler != null) {
            return calculateHandler.apply(request.request());
        }
        throw new UnsupportedOperationException("No PersonalTaxCalculator handler configured for calculate(Elected)");
    }

    @Override
    public MarginalRates marginalRates(Year year, Province province, int age) {
        if (marginalRatesHandler != null) {
            return marginalRatesHandler.apply(year, province, age);
        }
        if (delegate != null) {
            return delegate.marginalRates(year, province, age);
        }
        throw new UnsupportedOperationException("No PersonalTaxCalculator handler configured for marginalRates");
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

    public List<PersonalTaxRequest> calculateRequests() {
        return List.copyOf(calculateRequests);
    }

    public List<PersonalTaxRequest> optimizedRequests() {
        return List.copyOf(optimizedRequests);
    }

    public List<EstateGiftsCall> optimizedWithEstateGiftsCalls() {
        return List.copyOf(optimizedWithEstateGiftsCalls);
    }

    public List<PersonalTaxRequest> optimizedAndGivenRequests() {
        return List.copyOf(optimizedAndGivenRequests);
    }

    public List<EstateGiftsCall> optimizedAndGivenWithEstateGiftsCalls() {
        return List.copyOf(optimizedAndGivenWithEstateGiftsCalls);
    }

    public List<Elected<PersonalTaxRequest>> electedRequests() {
        return List.copyOf(electedRequests);
    }

    public List<PersonalTaxRequest> allRequests() {
        return List.copyOf(allRequests);
    }

    public void clearRecorded() {
        calculateRequests.clear();
        optimizedRequests.clear();
        optimizedWithEstateGiftsCalls.clear();
        optimizedAndGivenRequests.clear();
        optimizedAndGivenWithEstateGiftsCalls.clear();
        electedRequests.clear();
        allRequests.clear();
    }

    private static Optimized<PersonalTaxRequest, PersonalTaxResponse> wrapOptimized(
            PersonalTaxRequest request, PersonalTaxResponse response) {
        return Optimized.<PersonalTaxRequest, PersonalTaxResponse>builder()
                .request(Elected.of(request, List.of()))
                .result(response)
                .elections(List.of())
                .build();
    }

    private OptimizedAndGiven wrapOptimizedAndGiven(Optimized<PersonalTaxRequest, PersonalTaxResponse> optimized) {
        PersonalTaxResponse given = calculateElectedHandler != null
                ? calculateElectedHandler.apply(optimized.request())
                : optimized.result();
        return OptimizedAndGiven.builder().optimized(optimized).given(given).build();
    }

    public static final class Builder {

        private @Nullable PersonalTaxCalculator delegate;
        private @Nullable Function<PersonalTaxRequest, PersonalTaxResponse> calculateHandler;
        private @Nullable Function<PersonalTaxRequest, Optimized<PersonalTaxRequest, PersonalTaxResponse>>
                optimizedHandler;
        private @Nullable BiFunction<
                        PersonalTaxRequest, Map<PersonId, Money>, Optimized<PersonalTaxRequest, PersonalTaxResponse>>
                optimizedWithEstateGiftsHandler;
        private @Nullable Function<PersonalTaxRequest, OptimizedAndGiven> optimizedAndGivenHandler;
        private @Nullable BiFunction<PersonalTaxRequest, Map<PersonId, Money>, OptimizedAndGiven>
                optimizedAndGivenWithEstateGiftsHandler;
        private @Nullable Function<Elected<PersonalTaxRequest>, PersonalTaxResponse> calculateElectedHandler;
        private @Nullable BiFunction<Province, Province, Money> pensionSplitMarginHandler;
        private @Nullable Function<Province, ProvincialSolverBounds> solverBoundsHandler;
        private @Nullable MarginalRatesHandler marginalRatesHandler;
        private @Nullable Function<Year, TablesUsed> tablesUsedHandler;

        private Builder() {}

        public Builder delegate(PersonalTaxCalculator delegate) {
            this.delegate = requireNonNull(delegate);
            return this;
        }

        public Builder delegateToTestEngine() {
            return delegate(PersonalTaxEngineTestUtils.calculator());
        }

        public Builder onCalculate(Function<PersonalTaxRequest, PersonalTaxResponse> handler) {
            this.calculateHandler = requireNonNull(handler);
            return this;
        }

        public Builder onOptimized(
                Function<PersonalTaxRequest, Optimized<PersonalTaxRequest, PersonalTaxResponse>> handler) {
            this.optimizedHandler = requireNonNull(handler);
            return this;
        }

        public Builder onOptimizedWithEstateGifts(
                BiFunction<PersonalTaxRequest, Map<PersonId, Money>, Optimized<PersonalTaxRequest, PersonalTaxResponse>>
                        handler) {
            this.optimizedWithEstateGiftsHandler = requireNonNull(handler);
            return this;
        }

        public Builder onOptimizedAndGiven(Function<PersonalTaxRequest, OptimizedAndGiven> handler) {
            this.optimizedAndGivenHandler = requireNonNull(handler);
            return this;
        }

        public Builder onOptimizedAndGivenWithEstateGifts(
                BiFunction<PersonalTaxRequest, Map<PersonId, Money>, OptimizedAndGiven> handler) {
            this.optimizedAndGivenWithEstateGiftsHandler = requireNonNull(handler);
            return this;
        }

        public Builder onCalculateElected(Function<Elected<PersonalTaxRequest>, PersonalTaxResponse> handler) {
            this.calculateElectedHandler = requireNonNull(handler);
            return this;
        }

        public Builder onPensionSplitMargin(BiFunction<Province, Province, Money> handler) {
            this.pensionSplitMarginHandler = requireNonNull(handler);
            return this;
        }

        public Builder onSolverBounds(Function<Province, ProvincialSolverBounds> handler) {
            this.solverBoundsHandler = requireNonNull(handler);
            return this;
        }

        public Builder onMarginalRates(MarginalRatesHandler handler) {
            this.marginalRatesHandler = requireNonNull(handler);
            return this;
        }

        public Builder onTablesUsed(Function<Year, TablesUsed> handler) {
            this.tablesUsedHandler = requireNonNull(handler);
            return this;
        }

        public PersonalTaxTestDouble build() {
            return new PersonalTaxTestDouble(this);
        }
    }
}
