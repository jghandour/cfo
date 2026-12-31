package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.specification.SpecificationContextEngine;
import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.property.Arbitrary;
import com.jagsits.financial.common.specification.property.ForAll;
import com.jagsits.financial.common.specification.property.Property;
import com.jagsits.financial.common.specification.property.Provide;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.payroll.PayrollDeductionCalculator;
import com.jagsits.financial.personal.tax.specification.PersonalTaxRequestsEngine;
import org.assertj.core.api.WithAssertions;
import org.springframework.context.ApplicationContext;
import org.springframework.core.ResolvableType;

/**
 * Form T1A's amounts L and R as the calculator holds a T1A to them before filing the year ({@link
 * DefaultPersonalTaxCalculator#yearsLosses}, from income alone) are the year's returns' own (s. 111(8)'s non-capital
 * loss, the net capital loss) wherever the year files, its elections given.
 */
class YearsLossesTest implements WithAssertions {

    private static final ApplicationContext CONTEXT = SpecificationContextEngine.context();

    private static final PersonalTaxCalculator CALCULATOR = CONTEXT.getBean(PersonalTaxCalculator.class);

    private static final PersonalTaxNormalizer NORMALIZER = CONTEXT.getBean(PersonalTaxNormalizer.class);

    private static final DefaultPersonalTaxCalculator PURE = new DefaultPersonalTaxCalculator(
            new DefaultPersonalTaxEngine(
                    bean(ResolvableType.forClassWithGenerics(IndexedByYear.class, TaxTables.Federal.class)),
                    bean(ResolvableType.forClassWithGenerics(ByProvince.class, ProvincialTax.class)),
                    bean(ResolvableType.forClassWithGenerics(ByProvince.class, ProvincialTrustTax.class)),
                    CONTEXT.getBean(TaxPayments.class)),
            CONTEXT.getBean(PersonalTaxRules.class),
            CONTEXT.getBean(PayrollDeductionCalculator.class),
            CONTEXT.getBean(TaxPayments.class),
            "test");

    // The type argument is the caller's own, as the bean's type; a ResolvableType can't carry it.
    @SuppressWarnings("TypeParameterUnusedInFormals")
    private static <T> T bean(ResolvableType type) {
        return CONTEXT.<T>getBeanProvider(type).getObject();
    }

    @SuppressWarnings("unused")
    @Provide
    static Arbitrary<PersonalTaxRequest> requests() {
        return PersonalTaxRequestsEngine.requests();
    }

    @Property(tries = Tries.NORMAL, edgeCases = false)
    void theYearsLossesFromIncomeAreTheFiledReturns(@ForAll("requests") PersonalTaxRequest generated) {
        PersonalTaxResponse filed;
        PersonalTaxRequest written;
        try {
            written = CALCULATOR
                    .optimized(NORMALIZER.normalize(generated))
                    .request()
                    .request();
            filed = CALCULATOR.calculate(written);
        } catch (InvalidRequestException refused) {
            return;
        }
        var fromIncome = PURE.yearsLosses(written);
        filed.people()
                .forEach((id, person) -> assertThat(fromIncome.get(id))
                        .as(id::toString)
                        .isEqualTo(DefaultPersonalTaxEngine.YearsLosses.of(person.tax())));
    }
}
