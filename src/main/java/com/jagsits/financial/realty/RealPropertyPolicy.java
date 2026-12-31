package com.jagsits.financial.realty;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;

/**
 * The policy each real-property election left out of a request is chosen by, each left out its default
 * ({@code docs/api.md}, Policy names).
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class RealPropertyPolicy {

    public static final RealPropertyPolicy DEFAULT = builder().build();

    /**
     * How principal residence designation years (ITA s. 40(2)(b), s. 54) are chosen when {@code yearsDesignated} is left
     * out of a disposed eligible housing unit.
     */
    public enum PrincipalResidenceDesignation {
        /**
         * Each open overlap year goes to the eligible property in the family unit with the highest gain per year owned;
         * the disposed property takes at most the fewest years that reduce its gain to nil.
         */
        MOST_GAIN_PER_YEAR_FIRST,
        /** Every open year of the disposed property is designated to it, up to the fewest that reduce its gain to nil. */
        PROPERTY_SOLD_FIRST
    }

    /**
     * How much capital cost allowance (ITA s. 20(1)(a), Reg. 1100) is claimed when {@code capitalCostAllowanceClaimed}
     * is left out of a depreciable class.
     */
    public enum CapitalCostAllowance {
        /** Claim the maximum allowed under Reg. 1100(1), (2), (3), and (11). */
        IN_FULL,
        /** Claim no capital cost allowance. */
        NOT_ELECTED
    }

    /**
     * Whether a change-of-use election (ITA s. 45(2) or s. 45(3)) is made when {@code election} is left out of a
     * property's change of use.
     */
    public enum ChangeOfUse {
        /** Make the s. 45(2) or s. 45(3) election wherever the law permits it (not denied by s. 45(4)). */
        ELECTED,
        /** Do not elect; apply the deemed disposition and reacquisition under s. 45(1)(a). */
        NOT_ELECTED
    }

    @Statute(act = Act.INCOME_TAX_ACT, section = "40(2)(b)", name = "Principal residence")
    @NotNull
    @Builder.Default
    PrincipalResidenceDesignation principalResidenceDesignation =
            PrincipalResidenceDesignation.MOST_GAIN_PER_YEAR_FIRST;

    @Statute(act = Act.INCOME_TAX_ACT, section = "20(1)(a)", name = "Capital cost of property")
    @NotNull
    @Builder.Default
    CapitalCostAllowance capitalCostAllowance = CapitalCostAllowance.IN_FULL;

    @Statute(act = Act.INCOME_TAX_ACT, section = "45(2)", name = "Election where change of use")
    @NotNull
    @Builder.Default
    ChangeOfUse changeOfUse = ChangeOfUse.ELECTED;
}
