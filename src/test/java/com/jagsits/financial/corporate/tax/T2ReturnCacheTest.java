package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PrescribedRatesTestUtils;
import com.jagsits.financial.common.TimeLimitsTestUtils;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class T2ReturnCacheTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final LocalDate YEAR_END = LocalDate.parse("2026-12-31");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");

    @Test
    void windUpCachesMatchFreshCalculatorAcrossDividendAndGroupChanges() {
        var cached = CorporateTaxTestUtils.calculator();
        var normalizer = CorporateTaxTestUtils.normalizer();
        var tables = CorporateTaxTestUtils.tables();
        var provinces = CorporateTaxTestUtils.provinces();
        var timeLimits = TimeLimitsTestUtils.of();
        var referenceData = ReferenceDataTestUtils.of();
        var config = new CorporateTaxBeanConfig();

        var baseWindUp = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .taxYearEnd(YEAR_END)
                .activeBusinessIncome(Money.of(100_000))
                .opening(Opening.builder()
                        .notional(NotionalAccounts.builder()
                                .grip(Money.of(20_000))
                                .eligibleRdtoh(Money.of(5_000))
                                .nonEligibleRdtoh(Money.of(4_000))
                                .cda(Money.of(10_000))
                                .cdaNetGains(Money.of(10_000))
                                .cdaLifeInsurance(Money.ZERO)
                                .cdaCapitalDividendsReceived(Money.ZERO)
                                .cdaCapitalDividendsPaid(Money.ZERO)
                                .build())
                        .build())
                .windUp(WindUpYear.builder()
                        .cash(Money.of(80_000))
                        .paidUpCapital(Money.of(100))
                        .build())
                .build();

        // Repeated calls varying only dividendsPaid / windUp capital dividend hit preDividendsCache;
        // changing ABI/opening must miss and match a fresh uncached calculator.
        var req1 = CorporateTaxRequest.builder()
                .year(YEAR)
                .corporations(List.of(baseWindUp))
                .build();
        var req2 = CorporateTaxRequest.builder()
                .year(YEAR)
                .corporations(
                        List.of(baseWindUp.withDividendsPaid(Dividends.of(DividendType.ELIGIBLE, Money.of(5_000)))))
                .build();
        var req3 = CorporateTaxRequest.builder()
                .year(YEAR)
                .corporations(List.of(baseWindUp.withActiveBusinessIncome(Money.of(150_000))))
                .build();
        var holdCo = CorporateTaxYear.builder()
                .id(HOLDCO)
                .name("HoldCo")
                .taxYearEnd(YEAR_END)
                .activeBusinessIncome(Money.of(25_000))
                .build();
        var groupReq = CorporateTaxRequest.builder()
                .year(YEAR)
                .corporations(List.of(baseWindUp, holdCo))
                .build();

        for (var req : List.of(req1, req2, req1, req3, groupReq, groupReq)) {
            var normalized = normalizer.normalize(req);
            var fresh = config.corporateTaxCalculator(
                    tables, provinces, timeLimits, PrescribedRatesTestUtils.of(), referenceData, "test");
            assertThat(cached.calculate(normalized)).isEqualTo(fresh.calculate(normalized));
        }

        // Non-wind-up request bypasses wind-up cache and matches fresh calculator.
        var nonWindUp = normalizer.normalize(CorporateTaxRequest.builder()
                .year(YEAR)
                .corporations(List.of(requireNonNull(holdCo)))
                .build());
        var fresh = config.corporateTaxCalculator(
                tables, provinces, timeLimits, PrescribedRatesTestUtils.of(), referenceData, "test");
        assertThat(cached.calculate(nonWindUp)).isEqualTo(fresh.calculate(nonWindUp));
    }
}
