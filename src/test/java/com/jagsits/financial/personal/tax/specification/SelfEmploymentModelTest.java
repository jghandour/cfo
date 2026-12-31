package com.jagsits.financial.personal.tax.specification;

import com.jagsits.financial.common.specification.Tries;
import com.jagsits.financial.common.specification.personal.PersonalTaxCase;
import com.jagsits.financial.common.specification.personal.PersonalTaxModel;
import com.jagsits.financial.common.specification.personal.SelfEmployedCppModel;
import com.jagsits.financial.common.specification.property.Arbitrary;
import com.jagsits.financial.common.specification.property.Assume;
import com.jagsits.financial.common.specification.property.ForAll;
import com.jagsits.financial.common.specification.property.Property;
import com.jagsits.financial.common.specification.property.Provide;
import java.math.BigDecimal;
import java.util.ArrayList;
import org.assertj.core.api.WithAssertions;

/** The model against itself over the generator's businesses ({@link PersonalTaxGenerators#businesses}). */
class SelfEmploymentModelTest implements WithAssertions {

    /**
     * CPP Act s. 10: more sales are never fewer contributions (s. 19(d)'s exemption grows no faster than the earnings
     * it's worked on); lines 22200 and 31000 together are line 42100 (ITA s. 118.7 B(c): the credit is what the
     * contributions exceed s. 60(e)'s deduction by); and every drawn return works without the model failing.
     */
    // Most draws are refused or leave an election open, hence the ratio.
    @Property(tries = Tries.NORMAL, maxDiscardRatio = 100)
    void moreSalesAreNeverFewerContributions(@ForAll("withBusinesses") PersonalTaxCase c) {
        Assume.that(!c.businesses().isEmpty());
        Assume.that(PersonalTaxModel.refusals(c).isEmpty());
        Assume.that(PersonalTaxModel.openElections(c).isEmpty());
        var businesses = new ArrayList<>(c.businesses());
        var first = businesses.getFirst();
        businesses.set(
                0,
                first.toBuilder()
                        .grossSales(first.grossSales().add(BigDecimal.valueOf(1_000)))
                        .build());
        var more = c.toBuilder().businesses(businesses).build();
        var before = SelfEmployedCppModel.contributions(c);
        var after = SelfEmployedCppModel.contributions(more);
        assertThat(after.payable()).isGreaterThanOrEqualTo(before.payable());
        assertThat(before.deduction().add(before.credit())).isEqualByComparingTo(before.payable());
        assertThatCode(() -> PersonalTaxModel.exactLines(c)).doesNotThrowAnyException();
    }

    @SuppressWarnings("unused")
    @Provide
    static Arbitrary<PersonalTaxCase> withBusinesses() {
        return PersonalTaxGenerators.singles().flatMap(PersonalTaxGenerators::businesses);
    }
}
