package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.validation.InvalidRequestException;
import java.io.Serial;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;

/**
 * The calculator's refusals of a request inside a pass, each field typed so R1 reads it as not given; an {@link
 * InvalidRequestException} where the calculator returns ({@link #asInvalidRequest}).
 */
final class RefusedRequest extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    @SuppressWarnings("serial") // never serialized: caught inside the calculator
    private final List<Refusal> refusals;

    RefusedRequest(Collection<Refusal> refusals) {
        // Thrown and caught within a pass, often: no stack trace.
        super(null, null, false, false);
        this.refusals = List.copyOf(refusals);
    }

    List<Refusal> refusals() {
        return refusals;
    }

    /** The same refusals, of the preceding year at {@code index} of the loss year's request. */
    RefusedRequest inPrecedingYear(int index) {
        return new RefusedRequest(refusals.stream()
                .map(r -> r.withField(RefusedField.precedingYear(index, r.field())))
                .toList());
    }

    InvalidRequestException invalidRequest() {
        return new InvalidRequestException(refusals.stream().map(Refusal::error).toList());
    }

    /** What {@code calculation} returns, its refusals an {@link InvalidRequestException}. */
    static <T> T asInvalidRequest(Supplier<T> calculation) {
        try {
            return calculation.get();
        } catch (RefusedRequest refused) {
            throw refused.invalidRequest();
        }
    }
}
