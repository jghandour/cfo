package com.jagsits.financial.estate;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.ProvincialTrustSolverBounds;
import java.time.Year;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * Plain-Java Layer 2 test double for {@link EstateIncomeTaxCalculator}: records every T3 request and dispatches to a
 * programmable handler or an optional delegate (such as {@link EstateIncomeTaxTestUtils#CALCULATOR}).
 */
public final class EstateIncomeTaxTestDouble implements EstateIncomeTaxCalculator {

    private final @Nullable EstateIncomeTaxCalculator delegate;
    private final @Nullable Function<EstateIncomeTaxRequest, EstateIncomeTax> calculateHandler;
    private final @Nullable Function<Year, TablesUsed> tablesUsedHandler;
    private final @Nullable Function<Province, ProvincialTrustSolverBounds> solverBoundsHandler;

    private final List<EstateIncomeTaxRequest> requests = new CopyOnWriteArrayList<>();

    private EstateIncomeTaxTestDouble(Builder builder) {
        this.delegate = builder.delegate;
        this.calculateHandler = builder.calculateHandler;
        this.tablesUsedHandler = builder.tablesUsedHandler;
        this.solverBoundsHandler = builder.solverBoundsHandler;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static EstateIncomeTaxTestDouble create() {
        return builder().build();
    }

    public static EstateIncomeTaxTestDouble delegating(EstateIncomeTaxCalculator delegate) {
        return builder().delegate(requireNonNull(delegate)).build();
    }

    public static EstateIncomeTaxTestDouble delegatingToTestEstate() {
        return delegating(EstateIncomeTaxTestUtils.CALCULATOR);
    }

    @Override
    public EstateIncomeTax calculate(EstateIncomeTaxRequest request) {
        requests.add(request);
        if (calculateHandler != null) {
            return calculateHandler.apply(request);
        }
        if (delegate != null) {
            return delegate.calculate(request);
        }
        throw new UnsupportedOperationException("No EstateIncomeTaxCalculator handler configured for calculate");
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
    public ProvincialTrustSolverBounds solverBounds(Province province) {
        if (solverBoundsHandler != null) {
            return solverBoundsHandler.apply(province);
        }
        if (delegate != null) {
            return delegate.solverBounds(province);
        }
        return ProvincialTrustSolverBounds.ZERO;
    }

    public List<EstateIncomeTaxRequest> requests() {
        return List.copyOf(requests);
    }

    public void clearRecorded() {
        requests.clear();
    }

    public static final class Builder {

        private @Nullable EstateIncomeTaxCalculator delegate;
        private @Nullable Function<EstateIncomeTaxRequest, EstateIncomeTax> calculateHandler;
        private @Nullable Function<Year, TablesUsed> tablesUsedHandler;
        private @Nullable Function<Province, ProvincialTrustSolverBounds> solverBoundsHandler;

        private Builder() {}

        public Builder delegate(EstateIncomeTaxCalculator delegate) {
            this.delegate = requireNonNull(delegate);
            return this;
        }

        public Builder delegateToTestEstate() {
            return delegate(EstateIncomeTaxTestUtils.CALCULATOR);
        }

        public Builder onCalculate(Function<EstateIncomeTaxRequest, EstateIncomeTax> handler) {
            this.calculateHandler = requireNonNull(handler);
            return this;
        }

        public Builder onTablesUsed(Function<Year, TablesUsed> handler) {
            this.tablesUsedHandler = requireNonNull(handler);
            return this;
        }

        public Builder onSolverBounds(Function<Province, ProvincialTrustSolverBounds> handler) {
            this.solverBoundsHandler = requireNonNull(handler);
            return this;
        }

        public EstateIncomeTaxTestDouble build() {
            return new EstateIncomeTaxTestDouble(this);
        }
    }
}
