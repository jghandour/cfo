package com.jagsits.financial.personal.tax.specification;

import com.jagsits.financial.common.specification.personal.PersonalTaxCase;
import com.jagsits.financial.common.specification.personal.PersonalTaxModel;
import java.math.BigDecimal;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Total, net and taxable income, each case worked by hand from the Act before the model ran. */
class NetIncomeHandWorkedTest implements WithAssertions {

    /**
     * s. 3(a): employment 80,000, interest 1,500, the eligible dividend 10,000 grossed up 38% (s. 82(1)(b)(ii)(D)) to
     * 13,800, the other 2,000 grossed up 15% (s. 82(1)(b)(i)(B)) to 2,300; s. 3(b): half the 9,000 gain (s. 38(a)),
     * 4,500. Total 102,100. s. 3(c): less the enhanced contributions 600 (s. 60(e.1)) and the RRSP premiums 10,000
     * (s. 146(5)): 91,500, and taxable income the same (s. 2(2), no Division C deduction).
     */
    @Test
    void everyIncomeAndBothDeductions() {
        var c = PersonalTaxCase.nothing()
                .employmentIncome(dollars(80_000))
                .enhancedCppContributions(dollars(600))
                .interest(dollars(1_500))
                .eligibleDividends(dollars(10_000))
                .nonEligibleDividends(dollars(2_000))
                .capitalGains(dollars(9_000))
                .rrspDeduction(dollars(10_000))
                .build();
        assertThat(PersonalTaxModel.compare(c)).containsAllEntriesOf(lines("102100.00", "91500.00", "91500.00"));
    }

    /**
     * s. 3(b): the 20,000 loss exceeds the nil gains, so the paragraph's amount is nil and the loss reduces no other
     * income: total income is the interest, 5,000. s. 3(c): the 8,000 premiums exceed it, so nil, and s. 3(f) deems the
     * income nil.
     */
    @Test
    void aCapitalLossAndDeductionsAboveTheIncome() {
        var c = PersonalTaxCase.nothing()
                .interest(dollars(5_000))
                .capitalGains(dollars(-20_000))
                .rrspDeduction(dollars(8_000))
                .build();
        assertThat(PersonalTaxModel.compare(c)).containsAllEntriesOf(lines("5000.00", "0.00", "0.00"));
    }

    /** s. 3(a): a pension of 30,000 at 70 and a 1,000 dividend other than eligible grossed up 15% to 1,150: 31,150. */
    @Test
    void aPensionAndADividend() {
        var c = PersonalTaxCase.nothing()
                .age(70)
                .pensionIncome(dollars(30_000))
                .nonEligibleDividends(dollars(1_000))
                .build();
        assertThat(PersonalTaxModel.compare(c)).containsAllEntriesOf(lines("31150.00", "31150.00", "31150.00"));
    }

    /**
     * s. 117(2)(a): 14% of 50,000, 7,000. The credits at 14% (s. 248(1)): the basic personal amount 16,452 (income
     * below s. 117(2)(d)'s 181,440), the base contributions 2,000 and premiums 800 (s. 118.7), the employment amount
     * 1,501 (s. 118(10)): 20,753, 2,905.42; s. 118(11) nil (below 14% of 58,523). Net federal tax 4,094.58.
     */
    @Test
    void federalTaxOnASalary() {
        var c = PersonalTaxCase.nothing()
                .employmentIncome(dollars(50_000))
                .baseCppContributions(dollars(2_000))
                .eiPremiums(dollars(800))
                .build();
        assertThat(PersonalTaxModel.compare(c))
                .containsAllEntriesOf(Map.of(
                        "T1.33500", "20753.00", "T1.33800", "2905.42", "T1.34990", "0.00", "T1.42000", "4094.58"));
    }

    private static Map<String, String> lines(String total, String net, String taxable) {
        return Map.of(
                PersonalTaxModel.TOTAL_INCOME,
                total,
                PersonalTaxModel.NET_INCOME,
                net,
                PersonalTaxModel.TAXABLE_INCOME,
                taxable);
    }

    private static BigDecimal dollars(long amount) {
        return BigDecimal.valueOf(amount);
    }
}
