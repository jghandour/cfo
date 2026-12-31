package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Province;
import java.util.List;
import lombok.Builder;

/**
 * The provinces a plan's people and corporations can be in: those every area that works out their year has rules for
 * this year (a person's tax, benefits, probate and pay; a corporation's tax, HST and payroll tax).
 */
public interface PlanProvinces {

    Offered offered();

    /**
     * The provinces offered, and the default.
     *
     * @param defaultProvince where a person or corporation the plan places nowhere is taken to be, before it's derived
     */
    @Builder(toBuilder = true)
    record Offered(List<Province> people, List<Province> corporations, Province defaultProvince) {

        public Offered {
            people = List.copyOf(people);
            corporations = List.copyOf(corporations);
            requireNonNull(defaultProvince);
        }
    }
}
