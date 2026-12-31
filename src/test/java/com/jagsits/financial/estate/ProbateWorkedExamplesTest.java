package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.estate.ProbateTestUtils.calculate;

import com.jagsits.financial.common.Subdivision;
import com.jagsits.financial.estate.ProbateCalculator.Probate;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest.BankAccount;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest.RealEstate;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The probate calculator at whole cases worked by hand from the law before the engine ran, each with its working:
 * Ontario's Estate Administration Tax Act, 1998 (ss. 1(1), 2(6.1), 3), its Estate Information Return (9955E) and its
 * guide, O. Reg. 310/14 (ss. 2, 3(1)) and the Legislation Act, 2006 (ss. 88(2), 89(1), (2)).
 */
class ProbateWorkedExamplesTest implements WithAssertions {

    private static OntarioEstateInformationReturn estateReturn(Probate probate) {
        return (OntarioEstateInformationReturn) probate.provincial();
    }

    private static ProbateRequest.ProbateRequestBuilder savings(String balance) {
        return ProbateRequest.builder()
                .assets(List.of(BankAccount.builder()
                        .name("Savings")
                        .balance(money(balance))
                        .build()));
    }

    /**
     * The guide's Section D leaves out real estate situated outside Ontario: the certificate doesn't reach it, so a
     * Florida condo ($300,000, $50,000 owing) and a British Columbia cabin ($200,000) aren't in the value of the estate
     * (s. 1(1)), though they pass under the will (Estates Act s. 32(1)). The home in Ontario, $500,000 less $100,000
     * owing, $400,000 (line 1), and chequing, $40,000 (line 2): $440,000 (lines 6 and 7). Tax (s. 2(6.1)): 390 × $15 =
     * $5,850 (lines 9, 10 and 12, no deposit), one will's the same. Real estate outside the province, valued as the
     * estate's assets are: $250,000 + $200,000 = $450,000; nothing outside the estate.
     */
    @Test
    void realEstateSituatedOutsideTheProvinceIsLeftOutOfTheValue() {
        var probate = calculate(ProbateRequest.builder()
                .assets(List.of(
                        RealEstate.builder()
                                .name("Home")
                                .fairMarketValue(money("500000"))
                                .encumbrances(money("100000"))
                                .provinceOrState(Subdivision.CA_ON)
                                .build(),
                        RealEstate.builder()
                                .name("Florida condo")
                                .fairMarketValue(money("300000"))
                                .encumbrances(money("50000"))
                                .provinceOrState(Subdivision.US_FL)
                                .build(),
                        RealEstate.builder()
                                .name("Cabin")
                                .fairMarketValue(money("200000"))
                                .provinceOrState(Subdivision.CA_BC)
                                .build(),
                        BankAccount.builder()
                                .name("Chequing")
                                .balance(money("40000"))
                                .build()))
                .build());

        assertThat(probate.valueOfEstate()).isEqualTo(money("440000"));
        assertThat(probate.tax()).isEqualTo(money("5850"));
        assertThat(probate.singleWillTax()).isEqualTo(money("5850"));
        assertThat(probate.outsideEstateValue()).isEqualTo(money("0"));
        assertThat(probate.realEstateOutsideProvince()).isEqualTo(money("450000"));
        var estateReturn = estateReturn(probate);
        assertThat(estateReturn.realEstate()).isEqualTo(money("400000"));
        assertThat(estateReturn.bankAccounts()).isEqualTo(money("40000"));
        assertThat(estateReturn.totalEstateAssets()).isEqualTo(money("440000"));
        assertThat(estateReturn.roundedEstateAssets()).isEqualTo(money("440000"));
        assertThat(estateReturn.taxOverExemption()).isEqualTo(money("5850"));
        assertThat(estateReturn.taxPayable()).isEqualTo(money("5850"));
        assertThat(estateReturn.netTaxOwing()).isEqualTo(money("5850"));
    }

    /**
     * $150,000 of savings: tax ($150,000 − $50,000) / $1,000 × $15 = $1,500 (s. 2(6.1)), deposited with the application
     * on March 2, 2026 (s. 3(1), (2)), applied to the tax (s. 3(5)): line 11 $1,500, line 12 nil. The return is due 180
     * days after the certificate is issued (O. Reg. 310/14 s. 3(1)), April 15, 2026: October 12, Thanksgiving Day, a
     * holiday (s. 88(2) 8), so the next day that isn't one, Tuesday, October 13 (s. 89(1)).
     */
    @Test
    void aReturnDueOnAHolidayIsDueTheNextDay() {
        var probate = calculate(savings("150000")
                .probateApplied(day("2026-03-02"))
                .probateGranted(day("2026-04-15"))
                .deposit(money("1500"))
                .build());

        assertThat(probate.tax()).isEqualTo(money("1500"));
        assertThat(probate.deposited()).isEqualTo(day("2026-03-02"));
        var estateReturn = estateReturn(probate);
        assertThat(estateReturn.deposit()).isEqualTo(money("1500"));
        assertThat(estateReturn.netTaxOwing()).isEqualTo(money("0"));
        var due = estateReturn.findReturnDue().orElseThrow();
        assertThat(due.dueDate()).isEqualTo(day("2026-10-12"));
        assertThat(due.paymentDate()).isEqualTo(day("2026-10-13"));
    }

    /**
     * $150,000 of savings, $1,500 of tax deposited with the application on March 9, 2026: line 11 $1,500, line 12 nil.
     * The certificate issued the same day, the return is due 180 days on: Saturday, September 5, 2026. The Ministry is
     * open Monday to Friday (9955E), so the limit runs to the next day it is open (s. 89(2)): not Sunday, September 6 (s.
     * 88(2) 1), nor Monday, September 7, Labour Day (s. 88(2) 7, 89(1)): Tuesday, September 8.
     */
    @Test
    void aReturnDueOnASaturdayBeforeLabourDayIsDueTheTuesday() {
        var probate = calculate(savings("150000")
                .probateApplied(day("2026-03-09"))
                .probateGranted(day("2026-03-09"))
                .deposit(money("1500"))
                .build());

        assertThat(probate.tax()).isEqualTo(money("1500"));
        assertThat(probate.deposited()).isEqualTo(day("2026-03-09"));
        var estateReturn = estateReturn(probate);
        assertThat(estateReturn.deposit()).isEqualTo(money("1500"));
        assertThat(estateReturn.netTaxOwing()).isEqualTo(money("0"));
        var due = estateReturn.findReturnDue().orElseThrow();
        assertThat(due.dueDate()).isEqualTo(day("2026-09-05"));
        assertThat(due.paymentDate()).isEqualTo(day("2026-09-08"));
    }
}
