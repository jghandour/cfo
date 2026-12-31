package com.jagsits.financial.planning.account;

/** Test factory for {@link AccountNormalizer} without Spring. */
public final class SharedAccountTestUtils {

    private static final AccountNormalizer NORMALIZER = new SharedAccountBeanConfig().accountNormalizer();

    private SharedAccountTestUtils() {}

    public static AccountNormalizer normalizer() {
        return NORMALIZER;
    }
}
