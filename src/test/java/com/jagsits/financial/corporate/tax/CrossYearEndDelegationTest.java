package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.TreeMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Verifies {@link SafeIncome#trustPart}, {@link SafeIncome#attributedByDay},
 * {@link SubsidiaryDistributions#isSubstantiallyAll}, and {@link TransferredFromSubsidiary#fromClosing}.
 */
class CrossYearEndDelegationTest implements WithAssertions {

    private static final CorporationId PARENT = CorporationId.of("parent");
    private static final Ratio NINETY_PERCENT = Ratio.of(9, 10);

    @Test
    void safeIncomeTrustPartAndByDayApportionOpeningProportionally() {
        assertThat(SafeIncome.trustPart(Money.of(100_000), Money.of(30_000), Money.of(60_000)))
                .isEqualTo(Money.of(30_000));
        assertThat(SafeIncome.trustPart(Money.of(40_000), Money.of(30_000), Money.of(60_000)))
                .isEqualTo(Money.of(20_000));
        assertThat(SafeIncome.trustPart(Money.of(-10_000), Money.of(30_000), Money.of(60_000)))
                .isEqualTo(Money.ZERO);

        var byDay = new TreeMap<LocalDate, Money>();
        byDay.put(LocalDate.parse("2026-03-01"), Money.of(25_000));
        byDay.put(LocalDate.parse("2026-09-01"), Money.of(25_000));
        var attributed =
                SafeIncome.attributedByDay(Money.of(60_000), byDay, Money.of(100_000), TaxYear.calendar(Year.of(2026)));
        assertThat(attributed)
                .containsEntry(LocalDate.parse("2026-03-01"), Money.of(25_000))
                .containsEntry(LocalDate.parse("2026-09-01"), Money.of(5_000));
    }

    @Test
    void transferredFromSubsidiarySumsSameCalendarYearTaxesAndGatesInstalmentBases() {
        var passed = WindUpPaidOut.TransferredToParent.builder()
                .eligibleRdtoh(Money.of(5_000))
                .nonEligibleRdtoh(Money.of(2_000))
                .capitalGains(Money.of(10_000))
                .capitalDividendsReceived(Money.ZERO)
                .lifeInsurance(Money.ZERO)
                .capitalDividendsPayable(Money.ZERO)
                .gripAddition(Money.of(15_000))
                .capitalLosses(Money.ZERO)
                .nonCapitalLosses(List.of())
                .netCapitalLosses(List.of())
                .build();

        var firstYear = mockTax(Money.of(100_000), Money.of(200_000), Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO);
        var closingYear = mockTax(
                Money.of(50_000),
                Money.of(150_000),
                Money.of(12_000),
                Money.of(8_000),
                Money.of(9_000),
                Money.of(6_000));

        // When >= 90% distributed: both calendar-year returns summed for s. 88(1)(e.9), closing second bases carried.
        var full = TransferredFromSubsidiary.fromClosing(TransferredFromSubsidiary.ClosingInputs.builder()
                .passed(passed)
                .closingTax(closingYear)
                .sameCalendarYearTaxes(List.of(firstYear, closingYear))
                .subsidiaryProvince(Province.ON)
                .parentProvince(Province.ON)
                .onTheWindingUp(true)
                .substantiallyAll(true)
                .build());
        assertThat(full.getTaxableIncome()).isEqualTo(Money.of(150_000));
        assertThat(full.getBusinessLimit()).isEqualTo(Money.of(350_000));
        assertThat(full.getFirstInstalmentBase()).isEqualTo(Money.of(12_000));
        assertThat(full.getProvincialFirstInstalmentBase()).isEqualTo(Money.of(8_000));
        assertThat(full.getSecondInstalmentBase()).isEqualTo(Money.of(9_000));
        assertThat(full.getProvincialSecondInstalmentBase()).isEqualTo(Money.of(6_000));

        // When < 90% distributed (Reg. 5301(6) not met): instalment bases are zeroed while s. 88(1) pools remain.
        var partial = TransferredFromSubsidiary.fromClosing(TransferredFromSubsidiary.ClosingInputs.builder()
                .passed(passed)
                .closingTax(closingYear)
                .sameCalendarYearTaxes(List.of(firstYear, closingYear))
                .subsidiaryProvince(Province.ON)
                .parentProvince(Province.ON)
                .onTheWindingUp(false)
                .substantiallyAll(false)
                .build());
        assertThat(partial.getEligibleRdtoh()).isEqualTo(Money.of(5_000));
        assertThat(partial.getFirstInstalmentBase()).isEqualTo(Money.ZERO);
        assertThat(partial.getProvincialFirstInstalmentBase()).isEqualTo(Money.ZERO);
        assertThat(partial.getSecondInstalmentBase()).isEqualTo(Money.ZERO);
        assertThat(partial.getProvincialSecondInstalmentBase()).isEqualTo(Money.ZERO);
    }

    @Test
    void subsidiaryDistributionsRequiresNinetyPercentUnlessDistributedOnWindingUp() {
        var windUp = Mockito.mock(WindUpPaidOut.class);
        Mockito.when(windUp.partRatioOf(PARENT)).thenReturn(Ratio.of(89, 100));
        assertThat(SubsidiaryDistributions.isSubstantiallyAll(false, windUp, PARENT, NINETY_PERCENT))
                .isFalse();
        assertThat(SubsidiaryDistributions.isSubstantiallyAll(true, windUp, PARENT, NINETY_PERCENT))
                .isTrue();

        Mockito.when(windUp.partRatioOf(PARENT)).thenReturn(NINETY_PERCENT);
        assertThat(SubsidiaryDistributions.isSubstantiallyAll(false, windUp, PARENT, NINETY_PERCENT))
                .isTrue();
    }

    private static CorporateTax mockTax(
            Money taxableIncome,
            Money businessLimit,
            Money firstFed,
            Money firstProv,
            Money secondFed,
            Money secondProv) {
        var tax = Mockito.mock(CorporateTax.class, Mockito.RETURNS_DEEP_STUBS);
        var payments = Mockito.mock(InstalmentSchedule.class);
        Mockito.when(tax.taxableIncome()).thenReturn(taxableIncome);
        Mockito.when(tax.smallBusinessDeduction().businessLimit().businessLimitAfterAssignment())
                .thenReturn(businessLimit);
        Mockito.when(tax.payments()).thenReturn(payments);
        Mockito.when(payments.federalBase()).thenReturn(firstFed);
        Mockito.when(payments.provincialBase()).thenReturn(firstProv);
        Mockito.when(payments.secondFederalBase()).thenReturn(secondFed);
        Mockito.when(payments.secondProvincialBase()).thenReturn(secondProv);
        return tax;
    }
}
