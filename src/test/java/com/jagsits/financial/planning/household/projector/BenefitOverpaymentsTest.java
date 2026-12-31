package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator.ChildBenefitResponse;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** A notice of redetermination shows each benefit's overpayment: one that nets to nil with another isn't none. */
class BenefitOverpaymentsTest implements WithAssertions {

    @Test
    void partsThatCancelAreStillOverpayments() {
        var credits = BenefitOverpayments.builder()
                .salesTaxCredits(SalesTaxCreditsResponse.Overpaid.builder()
                        .groceriesAndEssentials(Money.of("5"))
                        .provincialBenefit(Money.of("-5"))
                        .build())
                .build();
        var child = BenefitOverpayments.builder()
                .childBenefits(ChildBenefitResponse.Overpaid.builder()
                        .canadaChildBenefit(Money.of("5"))
                        .childDisabilityBenefit(Money.ZERO)
                        .provincialChildBenefit(Money.of("-5"))
                        .build())
                .build();

        assertThat(credits.isNone()).isFalse();
        assertThat(child.isNone()).isFalse();
    }

    /** A second rework of a base year owes what the year's whole excess has beyond the first's. */
    @Test
    void beyondAnEarlierReworkIsPartByPart() {
        var first = BenefitOverpayments.builder()
                .salesTaxCredits(SalesTaxCreditsResponse.Overpaid.builder()
                        .groceriesAndEssentials(Money.of("10"))
                        .provincialBenefit(Money.ZERO)
                        .build())
                .build();
        var all = BenefitOverpayments.builder()
                .salesTaxCredits(SalesTaxCreditsResponse.Overpaid.builder()
                        .groceriesAndEssentials(Money.of("25"))
                        .provincialBenefit(Money.of("3.50"))
                        .build())
                .build();

        var more = all.minus(first).salesTaxCredits();

        assertThat(more).isNotNull();
        assertThat(more.groceriesAndEssentials()).isEqualTo(Money.of("15"));
        assertThat(more.provincialBenefit()).isEqualTo(Money.of("3.50"));
        assertThat(all.minus(BenefitOverpayments.NONE)).isEqualTo(all);
    }

    @Test
    void nilPartsAreNone() {
        var nil = BenefitOverpayments.builder()
                .salesTaxCredits(SalesTaxCreditsResponse.Overpaid.builder()
                        .groceriesAndEssentials(Money.ZERO)
                        .provincialBenefit(Money.ZERO)
                        .build())
                .build();

        assertThat(nil.isNone()).isTrue();
        assertThat(BenefitOverpayments.NONE.isNone()).isTrue();
    }
}
