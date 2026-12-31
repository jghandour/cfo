package com.jagsits.financial.common.reference;

import java.util.List;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class DefaultCalculators implements Calculators {

    private final List<Calculator> all;

    @Override
    public Calculator of(Class<? extends Calculator> type) {
        return all.stream()
                .filter(type::isInstance)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No calculator " + type.getSimpleName()));
    }
}
