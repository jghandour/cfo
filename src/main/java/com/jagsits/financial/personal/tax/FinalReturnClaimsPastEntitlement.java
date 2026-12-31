package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import java.io.Serial;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A final or separate return's given claims under ITA s. 118.93 (and its provincial counterpart) that exceed a line's
 * entitlement or the cross-return credit-total cap: the calculator refuses them on their paths.
 */
final class FinalReturnClaimsPastEntitlement extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    @SuppressWarnings("serial") // never serialized: caught where the request is validated
    private final PersonId id;

    @SuppressWarnings("serial") // never serialized: caught where the request is validated
    private final List<Violation> violations;

    FinalReturnClaimsPastEntitlement(PersonId id, List<Violation> violations) {
        super("separate return claims invalid: " + id);
        this.id = id;
        this.violations = List.copyOf(violations);
    }

    PersonId id() {
        return id;
    }

    List<Violation> violations() {
        return violations;
    }

    /**
     * One violation of the person's field, and its refusal message.
     *
     * @param most the most the line may claim, where it's refused past it alone ({@link Refusal#most})
     */
    @Builder
    record Violation(
            RefusedField.PersonField field,
            String message,
            @Nullable Money most) {}
}
