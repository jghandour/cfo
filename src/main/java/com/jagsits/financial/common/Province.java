package com.jagsits.financial.common;

import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum Province implements Jurisdiction {
    ON("Ontario", Subdivision.CA_ON);

    /**
     * Where a request that says nothing of where someone lives is taken to be: the only place a plan can't derive one.
     */
    public static final Province DEFAULT = ON;

    private final String title;

    /** Its ISO 3166-2 code's. */
    private final Subdivision subdivision;

    @Override
    public Optional<Province> findProvince() {
        return Optional.of(this);
    }
}
