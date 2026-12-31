package com.jagsits.financial.personal.benefit.credit;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import lombok.Builder;

@Builder(toBuilder = true)
public record SalesTaxCredits(
        @Statute(act = Act.INCOME_TAX_ACT, section = "122.5(3)", name = "Deemed payment on account of tax")
        @Statute(act = Act.INCOME_TAX_ACT, section = "122.5(3.004)", name = "Additional deemed payment — January 2026")
        Money groceriesAndEssentials,

        @StatuteByJurisdiction(by = ProvincialSalesTaxCredit.class, method = "paid")
        Money provincialBenefit)
        implements Deflatable<SalesTaxCredits> {

    public static final SalesTaxCredits NONE = SalesTaxCredits.builder().build();

    public SalesTaxCredits {
        requireNonNull(groceriesAndEssentials);
        requireNonNull(provincialBenefit);
    }

    public static SalesTaxCreditsBuilder builder() {
        return new SalesTaxCreditsBuilder().groceriesAndEssentials(Money.ZERO).provincialBenefit(Money.ZERO);
    }

    @Planner
    @JsonProperty
    public Money total() {
        return groceriesAndEssentials.plus(provincialBenefit);
    }

    public SalesTaxCredits plus(SalesTaxCredits other) {
        return SalesTaxCredits.builder()
                .groceriesAndEssentials(groceriesAndEssentials.plus(other.groceriesAndEssentials))
                .provincialBenefit(provincialBenefit.plus(other.provincialBenefit))
                .build();
    }

    @Override
    public SalesTaxCredits deflate(Factor inflationFactor) {
        return SalesTaxCredits.builder()
                .groceriesAndEssentials(groceriesAndEssentials.deflate(inflationFactor))
                .provincialBenefit(provincialBenefit.deflate(inflationFactor))
                .build();
    }
}
