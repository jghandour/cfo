package com.jagsits.financial.common;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.form.NamedBy;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * An election the request left out, as it was chosen: what it's named after (its form line or statute), its value,
 * and the policy or rule that chose it (empty where worked back from given figures rather than chosen by a policy).
 *
 * @param amount the value of an election of an amount
 * @param option the value of an election among named options (an instalment frequency or option): its request value
 * @param policy the policy or rule that chose it; {@code null} where worked back from given figures
 */
@Builder(toBuilder = true)
public record ElectionMade(
        String election,
        @NamedBy("election") @Nullable Money amount,
        @Nullable String option,
        @Nullable String policy) implements Deflatable<ElectionMade> {

    public ElectionMade {
        requireNonNull(election);
        if ((amount == null) == (option == null)) {
            throw new IllegalArgumentException("An election made is an amount or an option: " + election);
        }
    }

    @Override
    public ElectionMade deflate(Factor inflationFactor) {
        return amount == null
                ? this
                : toBuilder().amount(amount.deflate(inflationFactor)).build();
    }
}
