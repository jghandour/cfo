package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warning;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** The warnings of a return whose slips were chosen beside one given (ElectingT3Return's slipsWarnings). */
class ElectingT3ReturnWarningsTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);

    private static final PersonalTaxEngine engine = PersonalTaxEngineTestUtils.taxEngine();

    /**
     * $1,000 of interest, $500 paid to Alex on a slip given and $300 to Sam on none, line 28 given as $100 of income
     * and no losses: the trust's taxable income with it is the $200 it keeps and the $100, past nil, so s. 104(13.3)
     * voids the designation. The slips are within the income and box 21 is nil, so that is the return's one warning,
     * once.
     */
    @Test
    void aWarningThatIsNotOfTheSlipsIsKeptOnceBesideASlipGiven() {
        var tax = engine.graduatedRateEstate(
                YEAR,
                EstateIncome.builder()
                        .province(Province.ON)
                        .investmentIncome(Money.of(1_000))
                        .amountsDesignated(EstateIncome.Designations.builder()
                                .income(Money.of(100))
                                .taxableCapitalGains(Money.ZERO)
                                .build())
                        .allocations(List.of(
                                EstateAllocation.builder()
                                        .name("Alex")
                                        .otherIncome(Money.of(500))
                                        .slip(EstateAllocation.Slip.builder()
                                                .capitalGains(Money.ZERO)
                                                .nonEligibleDividends(Money.ZERO)
                                                .eligibleDividends(Money.ZERO)
                                                .foreignIncome(Money.ZERO)
                                                .otherIncome(Money.of(500))
                                                .build())
                                        .build(),
                                EstateAllocation.builder()
                                        .name("Sam")
                                        .otherIncome(Money.of(300))
                                        .build()))
                        .build(),
                InflationIndex.of(YEAR, Rate.ZERO));

        assertThat(tax.warnings()).extracting(Warning::code).containsExactly(T3Return.DESIGNATION_INVALID);
        assertThat(tax.incomeAllocations()).isEqualTo(Money.of(800));
        assertThat(tax.netIncome()).isEqualTo(Money.of(200));
    }
}
