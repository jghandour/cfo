package com.jagsits.financial.personal.benefit.cpp;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import lombok.Builder;

@Builder(toBuilder = true)
public record CppPensions(
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "46", name = "Amount of retirement pension")
        Money retirement,

        @Statute(act = Act.CANADA_PENSION_PLAN, section = "58", name = "Amount of survivor's pension")
        Money survivor,

        @Statute(act = Act.CANADA_PENSION_PLAN, section = "59.1", name = "Amount of post-retirement benefit")
        Money postRetirement,

        @Statute(act = Act.CANADA_PENSION_PLAN, section = "56(1)", name = "Amount of disability pension")
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "59.2", name = "Amount of post-retirement disability benefit")
        Money disability,

        @Statute(
                act = Act.CANADA_PENSION_PLAN,
                section = "59(1)",
                name = "Amount of disabled contributor's child's benefit and orphan's benefit")
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "59(2)", name = "Benefit for a part-time student")
        Money children,

        @Statute(act = Act.CANADA_PENSION_PLAN, section = "57", name = "Amount of death benefit")
        Money deathBenefit)
        implements Deflatable<CppPensions> {

    public static final CppPensions NONE = CppPensions.builder().build();

    public CppPensions {
        requireNonNull(retirement);
        requireNonNull(survivor);
        requireNonNull(postRetirement);
        requireNonNull(disability);
        requireNonNull(children);
        requireNonNull(deathBenefit);
    }

    public static CppPensionsBuilder builder() {
        return new CppPensionsBuilder()
                .retirement(Money.ZERO)
                .survivor(Money.ZERO)
                .postRetirement(Money.ZERO)
                .disability(Money.ZERO)
                .children(Money.ZERO)
                .deathBenefit(Money.ZERO);
    }

    @Planner
    @JsonProperty
    public Money total() {
        return retirement
                .plus(survivor)
                .plus(postRetirement)
                .plus(disability)
                .plus(children)
                .plus(deathBenefit);
    }

    public CppPensions plus(CppPensions other) {
        return CppPensions.builder()
                .retirement(retirement.plus(other.retirement))
                .survivor(survivor.plus(other.survivor))
                .postRetirement(postRetirement.plus(other.postRetirement))
                .disability(disability.plus(other.disability))
                .children(children.plus(other.children))
                .deathBenefit(deathBenefit.plus(other.deathBenefit))
                .build();
    }

    @Override
    public CppPensions deflate(Factor inflationFactor) {
        return CppPensions.builder()
                .retirement(retirement.deflate(inflationFactor))
                .survivor(survivor.deflate(inflationFactor))
                .postRetirement(postRetirement.deflate(inflationFactor))
                .disability(disability.deflate(inflationFactor))
                .children(children.deflate(inflationFactor))
                .deathBenefit(deathBenefit.deflate(inflationFactor))
                .build();
    }
}
