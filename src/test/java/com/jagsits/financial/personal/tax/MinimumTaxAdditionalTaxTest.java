package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * ITA s. 120.2(3), T691 Part 7 line 14: the additional tax carried forward is the minimum amount past (b) the tax
 * without any s. 126 deduction and (c) the special foreign tax credit's excess over the s. 126 credit deductible, at the
 * share (iii) the foreign taxes are of (iv) them without "2/3 of"; not Part 5's excess of minimum tax over regular tax.
 */
class MinimumTaxAdditionalTaxTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    /**
     * Worked by hand from the Act and T691 before the engine ran. 2026: $50,000 of foreign interest with $7,500 of its
     * tax (15%, nothing for s. 20(11)), a $500,000 gain and $153,000 of gifts claimed. Net and taxable income $300,000.
     *
     * <p>Tax on $300,000 $72,976.05 (8,193.22 + 11,997.01 + 16,742.70 + 22,342.18 + 13,700.94), less the basic personal
     * credit, 14% of $14,829 = $2,076.06, and the gifts' (s. 118.1(3)), $28 + 33% of $41,518 = $13,700.94 + 29% of
     * $111,282 = $32,271.78, $46,000.72: line 42900 $24,899.27. s. 126(1): the lesser of $7,500 and $24,899.27 ÷ 6 =
     * $4,149.88 deductible. s. 127.54(2): the greater of that and the lesser of 2/3 of $7,500 = $5,000 and 20.5% of
     * $50,000: $5,000. The minimum amount (s. 127.51): 20.5% of ($550,000 − $181,440) = $75,554.80 less $1,038.03 and
     * 80% of $46,000.72 = $36,800.58, $37,716.19.
     *
     * <p>s. 120.2(3): (a) $37,716.19 past (b) $24,899.27 and (c) ($5,000 − $4,149.88) × 2/3 = $566.75: $12,250.17, the
     * credit claimed or not. The minimum tax (s. 127.5, T691 Part 5 line 11): $37,716.19 − $5,000 = $32,716.19 past the
     * regular tax, $24,899.27 less the credit claimed: $11,966.80 with it in full, $7,816.92 with none.
     */
    @Test
    void additionalTaxIsTheMinimumAmountPastTheTaxWithoutTheCreditAndTheSpecialCreditsShare() {
        var full = calculate(null);
        assertThat(full.tax().minimumTax()).isEqualTo(Money.of("11966.80"));
        assertThat(full.tax().t691().additionalTaxes()).isEqualTo(Money.of("12250.17"));
        assertThat(full.carried()).isEqualTo(Map.of(Year.of(2026), Money.of("12250.17")));

        var none = calculate(Money.ZERO);
        assertThat(none.tax().minimumTax()).isEqualTo(Money.of("7816.92"));
        assertThat(none.tax().t691().additionalTaxes()).isEqualTo(Money.of("12250.17"));
        assertThat(none.carried()).isEqualTo(Map.of(Year.of(2026), Money.of("12250.17")));
    }

    private record Result(PersonalTax tax, Map<Year, Money> carried) {}

    private Result calculate(@Nullable Money creditClaimed) {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donations(Money.of("153000"))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(50)
                        .interestAndInvestmentIncome(Money.of("50000"))
                        .foreignNonBusinessIncome(Money.of("50000"))
                        .foreignNonBusinessTaxPaid(Money.of("7500"))
                        .foreignNonBusinessIncomeTaxDeducted(Money.ZERO)
                        .foreignTaxCreditClaimed(creditClaimed)
                        .sharesGainOrLoss(Money.of("500000"))
                        .giftsClaimed(Money.of("153000"))
                        .build()))
                .build();
        var response = calculator.calculate(normalizer.normalize(request));
        return new Result(
                Objects.requireNonNull(response.people().get(ALEX)).tax(),
                Objects.requireNonNull(response.carriedForward().minimumTax().get(ALEX)));
    }
}
