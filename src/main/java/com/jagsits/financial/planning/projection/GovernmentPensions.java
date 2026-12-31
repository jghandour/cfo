package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.personal.benefit.cpp.CppPensions;
import com.jagsits.financial.personal.benefit.oas.GisAmounts;
import com.jagsits.financial.personal.benefit.oas.OasAmounts;
import com.jagsits.financial.personal.benefit.oas.ProvincialGisSupplement;
import lombok.Builder;

/**
 * CPP, OAS, GIS, the Allowance and the province's top-up to the GIS received in a year, a person's or the household's,
 * in the calculators' types; total is what was paid (before the recovery tax, which is in the taxes).
 *
 * @param oas                 its recovery is the recovery tax up to the OAS pension: the 5000-D1 chart for line 25000
 *                            takes it from the pension first
 * @param supplementsRecovery the recovery tax past the OAS pension, taken from the GIS and the Allowance (T1 line
 *                            14600 holds both, and neither the Act nor CRA splits it between them)
 */
@Builder(toBuilder = true)
record GovernmentPensions(
        CppPensions cpp,
        OasAmounts oas,
        GisAmounts gis,

        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "22(3)", name = "Amount of allowance")
        Money allowance,

        @Statute(act = Act.INCOME_TAX_ACT, section = "180.2(2)", name = "Social benefits repayment")
        Money supplementsRecovery,

        @StatuteByJurisdiction(by = ProvincialGisSupplement.class, method = "monthly")
        Money provincialGisSupplement)
        implements Deflatable<GovernmentPensions> {

    public static final GovernmentPensions NONE = GovernmentPensions.builder()
            .cpp(CppPensions.NONE)
            .oas(OasAmounts.NONE)
            .gis(GisAmounts.NONE)
            .allowance(Money.ZERO)
            .supplementsRecovery(Money.ZERO)
            .provincialGisSupplement(Money.ZERO)
            .build();

    GovernmentPensions {
        requireNonNull(cpp);
        requireNonNull(oas);
        requireNonNull(gis);
        requireNonNull(allowance);
        requireNonNull(supplementsRecovery);
        requireNonNull(provincialGisSupplement);
    }

    @Planner
    @JsonProperty
    public Money total() {
        return cpp.total().plus(oas.gross()).plus(gis.total()).plus(allowance).plus(provincialGisSupplement);
    }

    @FormLine(form = Form.T1, line = "42200", name = "Social benefits repayment", precision = Precision.CENTS)
    @JsonProperty
    public Money recovery() {
        return oas.recovery().plus(supplementsRecovery);
    }

    GovernmentPensions plus(GovernmentPensions other) {
        return GovernmentPensions.builder()
                .cpp(cpp.plus(other.cpp))
                .oas(oas.plus(other.oas))
                .gis(gis.plus(other.gis))
                .allowance(allowance.plus(other.allowance))
                .supplementsRecovery(supplementsRecovery.plus(other.supplementsRecovery))
                .provincialGisSupplement(provincialGisSupplement.plus(other.provincialGisSupplement))
                .build();
    }

    @Override
    public GovernmentPensions deflate(Factor inflationFactor) {
        return GovernmentPensions.builder()
                .cpp(cpp.deflate(inflationFactor))
                .oas(oas.deflate(inflationFactor))
                .gis(gis.deflate(inflationFactor))
                .allowance(allowance.deflate(inflationFactor))
                .supplementsRecovery(supplementsRecovery.deflate(inflationFactor))
                .provincialGisSupplement(provincialGisSupplement.deflate(inflationFactor))
                .build();
    }
}
