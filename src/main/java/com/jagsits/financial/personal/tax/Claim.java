package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * An amount a return claims that the law leaves to the taxpayer or the legal representative ("may claim", "may
 * deduct"): the losses of other years (s. 111(1)), the minimum tax carryover (s. 120.2(1)), the gifts (s. 118.1(3)),
 * the foreign tax credit (s. 126(1)(a)). Either given, the amount its form line claims, or left out, chosen where the
 * return reads its room by the return's rule for it ({@link ReturnRules}), which the pure engine refuses without there
 * ({@link ReturnRules#require}). Read once from the request's field (null: left out, as the JSON keeps it) where the
 * return's income is built, so the return's lines never test for null.
 */
public sealed interface Claim {

    /** The request's field read: null is left out. */
    static Claim of(@Nullable Money given) {
        return given == null ? LeftOut.LEFT_OUT : Given.builder().amount(given).build();
    }

    /** The amount given, empty where left out. */
    Optional<Money> findGiven();

    /**
     * Whether the amount is given: what the elections' predicates ask (whether a return gives it, or leaves it to its
     * rule), where the amount itself isn't read.
     */
    default boolean isGiven() {
        return findGiven().isPresent();
    }

    /** The amount the form line claims. */
    @Builder(toBuilder = true)
    record Given(Money amount) implements Claim {

        public Given {
            requireNonNull(amount);
        }

        @Override
        public Optional<Money> findGiven() {
            return Optional.of(amount);
        }
    }

    /** Left to the return's rule. */
    enum LeftOut implements Claim {
        LEFT_OUT;

        @Override
        public Optional<Money> findGiven() {
            return Optional.empty();
        }
    }
}
