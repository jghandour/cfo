package com.jagsits.financial.common;

import java.util.Optional;

public enum Federal implements Jurisdiction {
    FEDERAL;

    @Override
    public String getTitle() {
        return "Federal";
    }

    @Override
    public Optional<Province> findProvince() {
        return Optional.empty();
    }
}
