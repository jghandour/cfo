package com.jagsits.financial.planning.person;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.planning.common.Normalized;
import java.time.Year;
import java.util.Set;
import lombok.Builder;

public interface TaxpayerNormalizer {

    Normalized<Taxpayer> normalize(Taxpayer taxpayer, PensionDefaults defaults, ResidenceDefault residence);

    @Builder(toBuilder = true)
    record PensionDefaults(int cppStartAge, int oasStartAge, int oasResidencyYears) {}

    /**
     * Where a taxpayer who lists no residence lives throughout.
     *
     * @param listed the provinces the plan lists (residences, corporations): one other than {@code province} makes it a
     *               guess, reported
     */
    @Builder(toBuilder = true)
    record ResidenceDefault(Province province, Set<Province> listed, Year startYear) {

        public ResidenceDefault {
            requireNonNull(province);
            listed = Set.copyOf(listed);
            requireNonNull(startYear);
        }
    }
}
