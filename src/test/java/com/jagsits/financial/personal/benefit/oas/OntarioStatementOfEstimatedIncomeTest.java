package com.jagsits.financial.personal.benefit.oas;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Optional;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * GAINS s. 6(2)(a)'s employment and other income, worked by hand from OAS Act s. 2 "income" before the engine ran: a
 * cessation in September 2026 estimates 2026, from a return as though without the salary that ceased, its employment
 * lines those of the salary that goes on ($20,000 of pay, $300 of EI premiums, $1,000 of base and $200 of enhanced CPP
 * contributions): employment income $20,000 - $300 - $1,000 - $200 = $18,500 ((a)(ii), (iii)); other income its net
 * income less $100 of unused dividend tax credit times the factor (d) and less the pay, $20,000.
 */
class OntarioStatementOfEstimatedIncomeTest implements WithAssertions {

    private static final YearMonth CEASED = YearMonth.parse("2026-09");
    private static final Year RETURN_YEAR = Year.of(2025);

    /** The factor of the return's year (2), not another year's: $30,000 - $200 - $20,000 = $9,800. */
    @Test
    void theOtherIncomeTakesTheFactorOfTheReturnsYear() {
        var statement = filed(asThough(30_000));

        assertThat(statement.getEmploymentIncome()).isEqualTo(Money.of(18_500));
        assertThat(statement.getOtherIncome()).isEqualTo(Money.of(9_800));
    }

    /** Deductions past the rest: $19,000 - $200 - $20,000 = -$1,200, below nil, set against the employment income. */
    @Test
    void theOtherIncomeMayBeBelowNil() {
        var statement = filed(asThough(19_000));

        assertThat(statement.getEmploymentIncome()).isEqualTo(Money.of(18_500));
        assertThat(statement.getOtherIncome()).isEqualTo(Money.of(-1_200));
    }

    /** A year with no return and no pay: nil both. */
    @Test
    void aNilReturnHasNoIncome() {
        var nil = GisRequest.BaseYearReturn.builder().netIncome(Money.ZERO).build();

        var statement = filed(nil);

        assertThat(statement.getEmploymentIncome()).isEqualTo(Money.ZERO);
        assertThat(statement.getOtherIncome()).isEqualTo(Money.ZERO);
    }

    /**
     * U.S. social security benefits are private pension income (Reg. 874 s. 1(1) "private pension income" (f)), so
     * defined income: falling from $1,000 a month to $400 in September 2026, a loss under s. 6(3), whose (b) counts the
     * defined income from the loss's month, September to December's 4 × $400 = $1,600.
     */
    @Test
    void aFallInUsSocialSecurityBenefitsIsALossOfPrivatePensionIncome() {
        var benefits = new ArrayList<Money>();
        for (int m = 1; m <= 12; m++) {
            benefits.add(Money.of(m < CEASED.getMonthValue() ? 1_000 : 400));
        }
        var none = Collections.nCopies(12, Money.ZERO);
        var year = ProvincialGisSupplement.EstimatedYear.builder()
                .asThough(ProvincialGisSupplement.YearReturn.builder()
                        .year(RETURN_YEAR)
                        .filed(asThough(30_000))
                        .build())
                .oasBenefits(none)
                .provincialSupplements(none)
                .cppBenefits(none)
                .cppSurvivorAndDisabilityPensions(none)
                .usSocialSecurityBenefits(benefits)
                .build();

        var statement = OntarioStatementOfEstimatedIncome.filed(
                BenefitYear.of(CEASED),
                GisRequest.EstimatedIncome.Event.PENSION_REDUCED,
                CEASED,
                estimated -> estimated.equals(Year.from(CEASED)) ? Optional.of(year) : Optional.empty(),
                factorYear -> Factor.of(2));

        assertThat(statement).hasValueSatisfying(s -> {
            assertThat(s.findPrivatePensionLoss()).contains(true);
            assertThat(s.getDefinedIncome()).isEqualTo(Money.of(1_600));
        });
    }

    private static GisRequest.BaseYearReturn asThough(long netIncome) {
        return GisRequest.BaseYearReturn.builder()
                .netIncome(Money.of(netIncome))
                .unusedDividendTaxCredit(Money.of(100))
                .employmentIncome(Money.of(20_000))
                .eiPremiums(Money.of(300))
                .cppContributions(Money.of(1_000))
                .enhancedCppContributions(Money.of(200))
                .build();
    }

    private static OntarioEstimatedIncome filed(GisRequest.BaseYearReturn asThough) {
        var none = Collections.nCopies(12, Money.ZERO);
        var year = ProvincialGisSupplement.EstimatedYear.builder()
                .asThough(ProvincialGisSupplement.YearReturn.builder()
                        .year(RETURN_YEAR)
                        .filed(asThough)
                        .build())
                .oasBenefits(none)
                .provincialSupplements(none)
                .cppBenefits(none)
                .cppSurvivorAndDisabilityPensions(none)
                .usSocialSecurityBenefits(none)
                .build();
        return OntarioStatementOfEstimatedIncome.filed(
                        BenefitYear.of(CEASED),
                        GisRequest.EstimatedIncome.Event.CEASED_EMPLOYMENT,
                        CEASED,
                        estimated -> estimated.equals(Year.from(CEASED)) ? Optional.of(year) : Optional.empty(),
                        factorYear -> Factor.of(factorYear.equals(RETURN_YEAR) ? 2 : 100))
                .orElseThrow();
    }
}
