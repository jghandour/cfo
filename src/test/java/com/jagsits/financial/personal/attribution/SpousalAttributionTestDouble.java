package com.jagsits.financial.personal.attribution;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * Plain-Java Layer 2 test double for {@link SpousalAttributionCalculator}: records every attribution request and
 * dispatches to a programmable handler or an optional delegate (such as
 * {@link SpousalAttributionTestUtils#CALCULATOR}).
 */
public final class SpousalAttributionTestDouble implements SpousalAttributionCalculator {

    private final @Nullable SpousalAttributionCalculator delegate;
    private final @Nullable Function<SpousalAttributionRequest, SpousalAttributionResponse> calculateHandler;
    private final @Nullable Function<Year, TablesUsed> tablesUsedHandler;
    private final List<SpousalAttributionRequest> requests = new CopyOnWriteArrayList<>();

    private SpousalAttributionTestDouble(Builder builder) {
        this.delegate = builder.delegate;
        this.calculateHandler = builder.calculateHandler;
        this.tablesUsedHandler = builder.tablesUsedHandler;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static SpousalAttributionTestDouble delegating(SpousalAttributionCalculator delegate) {
        return builder().delegate(requireNonNull(delegate)).build();
    }

    public static SpousalAttributionTestDouble delegatingToTestSpousalAttribution() {
        return delegating(SpousalAttributionTestUtils.CALCULATOR);
    }

    @Override
    public SpousalAttributionResponse calculate(SpousalAttributionRequest request) {
        requests.add(request);
        if (calculateHandler != null) {
            return calculateHandler.apply(request);
        }
        if (delegate != null) {
            return delegate.calculate(request);
        }
        throw new UnsupportedOperationException("No SpousalAttributionCalculator handler configured for calculate");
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

    @Override
    public boolean excepted(SpousalAttributionRequest.DirectLoan loan) {
        if (delegate != null) {
            return delegate.excepted(loan);
        }
        throw new UnsupportedOperationException("No SpousalAttributionCalculator delegate configured for excepted");
    }

    @Override
    public Money deductibleInterest(Money paid, Money payable, Money payableOnMoneyUsed) {
        if (delegate != null) {
            return delegate.deductibleInterest(paid, payable, payableOnMoneyUsed);
        }
        throw new UnsupportedOperationException(
                "No SpousalAttributionCalculator delegate configured for deductibleInterest");
    }

    public List<SpousalAttributionRequest> requests() {
        return List.copyOf(requests);
    }

    public void clear() {
        requests.clear();
    }

    public static final class Builder {

        private @Nullable SpousalAttributionCalculator delegate;
        private @Nullable Function<SpousalAttributionRequest, SpousalAttributionResponse> calculateHandler;
        private @Nullable Function<Year, TablesUsed> tablesUsedHandler;

        public Builder delegate(SpousalAttributionCalculator delegate) {
            this.delegate = requireNonNull(delegate);
            return this;
        }

        public Builder calculateHandler(Function<SpousalAttributionRequest, SpousalAttributionResponse> handler) {
            this.calculateHandler = requireNonNull(handler);
            return this;
        }

        public Builder tablesUsedHandler(Function<Year, TablesUsed> handler) {
            this.tablesUsedHandler = requireNonNull(handler);
            return this;
        }

        public SpousalAttributionTestDouble build() {
            return new SpousalAttributionTestDouble(this);
        }
    }
}
