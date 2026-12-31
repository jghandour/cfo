package com.jagsits.financial.personal.benefit.child;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import lombok.Builder;

@Builder(toBuilder = true)
public record ChildBenefits(
        @Statute(act = Act.INCOME_TAX_ACT, section = "122.61(1)", name = "Canada child benefit")
        Money canadaChildBenefit,

        @Statute(act = Act.INCOME_TAX_ACT, section = "122.61(1)", name = "Canada child benefit")
        Money childDisabilityBenefit,

        @StatuteByJurisdiction(by = ProvincialChildBenefit.class, method = "annual")
        Money provincialChildBenefit)
        implements Deflatable<ChildBenefits> {

    public static final ChildBenefits NONE = ChildBenefits.builder().build();

    public ChildBenefits {
        requireNonNull(canadaChildBenefit);
        requireNonNull(childDisabilityBenefit);
        requireNonNull(provincialChildBenefit);
    }

    public static ChildBenefitsBuilder builder() {
        return new ChildBenefitsBuilder()
                .canadaChildBenefit(Money.ZERO)
                .childDisabilityBenefit(Money.ZERO)
                .provincialChildBenefit(Money.ZERO);
    }

    @Statute(act = Act.INCOME_TAX_ACT, section = "122.61(1)", name = "Canada child benefit")
    @StatuteByJurisdiction(by = ProvincialChildBenefit.class, method = "annual")
    @JsonProperty
    public Money total() {
        return canadaChildBenefit.plus(childDisabilityBenefit).plus(provincialChildBenefit);
    }

    public ChildBenefits plus(ChildBenefits other) {
        return ChildBenefits.builder()
                .canadaChildBenefit(canadaChildBenefit.plus(other.canadaChildBenefit))
                .childDisabilityBenefit(childDisabilityBenefit.plus(other.childDisabilityBenefit))
                .provincialChildBenefit(provincialChildBenefit.plus(other.provincialChildBenefit))
                .build();
    }

    @Override
    public ChildBenefits deflate(Factor inflationFactor) {
        return ChildBenefits.builder()
                .canadaChildBenefit(canadaChildBenefit.deflate(inflationFactor))
                .childDisabilityBenefit(childDisabilityBenefit.deflate(inflationFactor))
                .provincialChildBenefit(provincialChildBenefit.deflate(inflationFactor))
                .build();
    }
}
