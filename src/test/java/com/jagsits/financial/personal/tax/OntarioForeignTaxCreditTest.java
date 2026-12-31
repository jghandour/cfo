package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PayerId;
import com.jagsits.financial.common.id.PersonId;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Taxation Act, 2007 s. 21(3) (T2036 Note (1)): under federal minimum tax, line 2 is the special foreign tax credit; and
 * the s. 20(12) rule's room ({@code CREDIT_FIRST}) counts that credit as the federal part there.
 */
class OntarioForeignTaxCreditTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    /**
     * Worked by hand from the Acts and the forms before the engine ran. 2026: $50,000 of foreign interest with $7,500
     * of its tax (15%, nothing for s. 20(11) to deduct, none deducted under s. 20(12)), a $500,000 gain and $153,000 of
     * gifts claimed. Net income $300,000, the foreign share 1/6.
     *
     * <p>Federal: tax on $300,000 $72,976.05, less about $2,076 for the basic personal amount and $46,000.72 for the
     * gifts (s. 118.1(3): $28 + 33% of the $41,518 over the top bracket's start + 29% of the rest), leaves about
     * $24,900, so s. 126(1) allows about $4,150 (T2209 line 3, under the $7,500). The special foreign tax credit (s.
     * 127.54(2), T691 Part 4): the greater of that and the lesser of 2/3 of $7,500 = $5,000 and 20.5% of $50,000 =
     * $10,250: $5,000. The minimum amount, 20.5% of $550,000 less the $181,440 exemption, $75,554.80, less half the
     * basic personal credit and 80% of the gifts', about $37,700, less the $5,000, passes the regular tax after its
     * credit (about $20,750): the minimum tax applies.
     *
     * <p>Ontario: s. 21(3)'s D is $5,000 × C ÷ I, C the $7,500 and I the foreign taxes without "2/3 of", the same
     * $7,500: $5,000 (line 2), leaving A = $2,500 (line 3). Ontario's tax otherwise payable, about $31,404 on the
     * brackets less $656 and $17,062.58 for the credits, $13,685, with about $3,819 of surtax, is about $17,500, a
     * sixth of it about $2,917 (line 4): the credit is A, $2,500 (line 5). Under s. 21(2)'s D it would be $7,500 less
     * the $4,150.
     */
    @Test
    void lineTwoIsTheSpecialForeignTaxCreditUnderMinimumTax() {
        var tax = calculate(Money.ZERO);
        var t2036 = Objects.requireNonNull(((OntarioTaxAmounts) tax.provincial()).t2036());

        assertThat(tax.netIncome()).isEqualTo(Money.of("300000"));
        assertThat(tax.minimumTax().isPositive()).isTrue();
        assertThat(tax.t691().specialForeignTaxCredit()).isEqualTo(Money.of("5000"));
        assertThat(Objects.requireNonNull(tax.t2209()).nonBusinessForeignTaxCredit())
                .isBetween(Money.of("4100"), Money.of("4200"));
        assertThat(t2036.nonBusinessForeignTaxPaid()).isEqualTo(Money.of("7500"));
        assertThat(t2036.federalForeignTaxCredit()).isEqualTo(Money.of("5000"));
        assertThat(t2036.remainingForeignTax()).isEqualTo(Money.of("2500"));
        assertThat(t2036.provincialTaxLimit()).isBetween(Money.of("2800"), Money.of("3000"));
        assertThat(t2036.provincialForeignTaxCredit()).isEqualTo(Money.of("2500"));
        assertThat(tax.provincial().foreignTaxCredit()).isEqualTo(Money.of("2500"));
    }

    /**
     * Worked by hand from the convention before the engine ran: the case above with the s. 20(12) deduction left to the
     * rule. At none deducted the minimum tax applies, so the room's federal part is the special foreign tax credit,
     * $5,000, not line 40500's $4,149.88 (MinimumTaxAdditionalTaxTest); with Ontario's $2,500 that is the whole
     * $7,500, nothing left uncovered: the rule deducts nothing, and the return is the one above (the minimum tax
     * $11,966.80 with the credit in full). Counting line 40500, $850.12 would have been left uncovered at none
     * deducted (the old rule's rounds settled on $548.65, the engine's figure, run after).
     */
    @Test
    void ruleCountsTheSpecialForeignTaxCreditWhereMinimumTaxApplies() {
        var tax = calculate(null);

        assertThat(tax.foreignNonBusinessIncomeTaxDeducted()).isNull();
        assertThat(tax.minimumTax()).isEqualTo(Money.of("11966.80"));
        assertThat(tax.t691().specialForeignTaxCredit()).isEqualTo(Money.of("5000"));
        assertThat(tax.provincial().foreignTaxCredit()).isEqualTo(Money.of("2500"));
        assertThat(tax).isEqualTo(calculate(Money.ZERO));
    }

    /**
     * Worked by hand from the Act before the engine ran. 2026: $26,800 of foreign interest with $4,020 of its tax (15%,
     * none deducted under s. 20(12)) and $4,350 of eligible dividends, $6,003 grossed up, Ontario's credit 36.3158% of
     * the $1,653 gross-up, $600.30 (s. 19.1). Ontario's tax, 5.05% of $32,803, $1,656.55, less $655.94 for the basic
     * personal amount: $1,000.61, no surtax. The return's s. 20 reduction is $600 (twice the $300) less the $400.31
     * left after the dividend credit: $199.69. s. 21(4) para. 2 works the tax otherwise payable without s. 19.1, so
     * its reduction is on the $1,000.61, past $600: nil. B is $1,000.61 × $26,800 ÷ $32,803, $817.50 (T2036 line 4),
     * not ($1,000.61 − $199.69) × the share. The credit is A ($4,020 less the federal $1,387.50) up to B, and the tax
     * left, $200.62, caps it.
     */
    @Test
    void theTaxOtherwisePayablesReductionIsOnTheTaxBeforeTheDividendTaxCredit() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(50)
                        .interestAndInvestmentIncome(Money.of("26800"))
                        .foreignNonBusinessIncome(Money.of("26800"))
                        .foreignNonBusinessTaxPaid(Money.of("4020"))
                        .foreignNonBusinessIncomeTaxDeducted(Money.ZERO)
                        .t5Slips(List.of(T5Slip.builder()
                                .payerId(PayerId.of("payer"))
                                .eligibleDividends(Money.of("4350"))
                                .build()))
                        .build()))
                .build();
        var tax = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(ALEX))
                .tax();
        var ontario = (OntarioTaxAmounts) tax.provincial();
        var t2036 = Objects.requireNonNull(ontario.t2036());

        assertThat(tax.netIncome()).isEqualTo(Money.of("32803"));
        assertThat(ontario.dividendTaxCredit()).isEqualTo(Money.of("600.30"));
        assertThat(ontario.taxReduction()).isEqualTo(Money.of("199.69"));
        assertThat(t2036.provincialTaxLimit()).isEqualTo(Money.of("817.50"));
        assertThat(t2036.provincialForeignTaxCredit()).isEqualTo(Money.of("200.62"));
    }

    /**
     * Worked by hand from the Act before the engine ran. 2026: $25,000 of foreign interest with $3,750 of its tax, $30,000
     * of eligible dividends ($41,400 grossed up, Ontario's credit 36.3158% of the $11,400 gross-up, $4,140) and $1,000
     * of federal minimum tax carried in, all deducted (the federal tax before its dividend credit, about $7,500, less
     * about $6,218 of it, no minimum amount under the exemption). Ontario's tax on $66,400, $2,721.50 + 9.15% of
     * $12,509, $3,866.07, less $655.94: $3,210.13, under the dividend credit, so s. 15(1)(a)'s room on the return is
     * nil and no carryover is taken. s. 21(4) para. 2 reads the Division without s. 19.1, so there the room is the
     * $3,210.13 and s. 15(4)'s $1,000 × 5.05% ÷ 20.5%, $246.34, comes off: $2,963.79, no surtax, no reduction (past
     * $600). B is $2,963.79 × $25,000 ÷ $66,400, $1,115.88 (T2036 line 4), not $3,210.13's share, $1,208.63. Ontario's
     * tax is nil after the dividend credit, so the credit is nil.
     */
    @Test
    void theTaxOtherwisePayablesCarryoverRoomTakesNoDividendTaxCreditOff() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(50)
                        .interestAndInvestmentIncome(Money.of("25000"))
                        .foreignNonBusinessIncome(Money.of("25000"))
                        .foreignNonBusinessTaxPaid(Money.of("3750"))
                        .foreignNonBusinessIncomeTaxDeducted(Money.ZERO)
                        .t5Slips(List.of(T5Slip.builder()
                                .payerId(PayerId.of("payer"))
                                .eligibleDividends(Money.of("30000"))
                                .build()))
                        .minimumTaxCarriedForward(Map.of(Year.of(2024), Money.of("1000")))
                        .build()))
                .build();
        var tax = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(ALEX))
                .tax();
        var ontario = (OntarioTaxAmounts) tax.provincial();
        var t2036 = Objects.requireNonNull(ontario.t2036());

        assertThat(tax.netIncome()).isEqualTo(Money.of("66400"));
        assertThat(tax.findMinimumTaxCarryoverApplied()).contains(Money.of("1000"));
        assertThat(ontario.dividendTaxCredit()).isEqualTo(Money.of("4140"));
        assertThat(ontario.minimumTaxCredit()).isEqualTo(Money.ZERO);
        assertThat(t2036.provincialTaxLimit()).isEqualTo(Money.of("1115.88"));
        assertThat(t2036.provincialForeignTaxCredit()).isEqualTo(Money.ZERO);
    }

    /**
     * Taxation Act, 2007 s. 21(3): under federal minimum tax, D = specialCredit × (C / I), where C includes U.S. state
     * tax on U.S. social security benefits (s. 21(4) para. 1, ITA s. 126(6)) while I (ITA s. 127.54(1) foreign taxes
     * without "2/3 of") excludes that state tax. When C > I > 0, D can exceed C and A = max(C − D, 0) = $0.00 (never
     * negative).
     *
     * <p>2026: $1,000 of foreign interest with $150 of foreign tax (I = $150), $10,000 of U.S. social security benefits
     * with $100 of state tax (less 15% treaty-exempt portion under s. 126(7)(i) = $85.00 creditable, so C = $150 + $85
     * = $235), plus $500,000 of capital gains and $153,000 of gifts so federal minimum tax applies and s. 126(1) allows
     * $235.00 federally (`specialCredit = max(235, 100) = 235.00`). Then D = $235.00 × (235 / 150) = $368.17 > C =
     * $235.00, so A = $0.00 and Ontario's foreign tax credit is $0.00.
     */
    @Test
    void minimumTaxMultipliesSpecialCreditByCToIRatioWhenStateTaxPresent() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donations(Money.of("153000"))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(65)
                        .interestAndInvestmentIncome(Money.of("1000"))
                        .foreignNonBusinessIncome(Money.of("1000"))
                        .foreignNonBusinessTaxPaid(Money.of("150"))
                        .foreignNonBusinessIncomeTaxDeducted(Money.ZERO)
                        .usSocialSecurityBenefits(Money.of("10000"))
                        .usSocialSecurityBenefitsStateTaxed(Money.of("10000"))
                        .usSocialSecurityStateTaxPaid(Money.of("100"))
                        .sharesGainOrLoss(Money.of("500000"))
                        .giftsClaimed(Money.of("153000"))
                        .build()))
                .build();
        var tax = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(ALEX))
                .tax();
        var t2036 = Objects.requireNonNull(((OntarioTaxAmounts) tax.provincial()).t2036());

        assertThat(tax.minimumTax().isPositive()).isTrue();
        assertThat(t2036.nonBusinessForeignTaxPaid()).isEqualTo(Money.of("235"));
        assertThat(t2036.federalForeignTaxCredit()).isEqualTo(Money.of("368.17"));
        assertThat(t2036.remainingForeignTax()).isEqualTo(Money.ZERO);
        assertThat(t2036.provincialForeignTaxCredit()).isEqualTo(Money.ZERO);
    }

    /**
     * Taxation Act, 2007 s. 21(3) when I = $0.00 (only U.S. state tax on U.S. social security benefits is paid under
     * federal minimum tax): the ratio C / I is taken as 1 so D = specialCredit = federalAllowed (avoiding a double
     * provincial credit on tax already credited federally, while still leaving C − D for Ontario when federalAllowed
     * &lt; C).
     */
    @Test
    void minimumTaxWithOnlyStateTaxOnUsSocialSecurityUsesRatioOne() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donations(Money.of("153000"))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(65)
                        .foreignNonBusinessIncomeTaxDeducted(Money.ZERO)
                        .usSocialSecurityBenefits(Money.of("10000"))
                        .usSocialSecurityBenefitsStateTaxed(Money.of("10000"))
                        .usSocialSecurityStateTaxPaid(Money.of("1500"))
                        .sharesGainOrLoss(Money.of("500000"))
                        .giftsClaimed(Money.of("153000"))
                        .build()))
                .build();
        var tax = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(ALEX))
                .tax();
        var t2036 = Objects.requireNonNull(((OntarioTaxAmounts) tax.provincial()).t2036());

        assertThat(tax.minimumTax().isPositive()).isTrue();
        // $1,500 state tax paid on U.S. social security less 15% treaty-exempt portion (s. 126(7)(i)) = $1,275.00.
        assertThat(t2036.nonBusinessForeignTaxPaid()).isEqualTo(Money.of("1275"));
        assertThat(t2036.federalForeignTaxCredit()).isEqualTo(tax.t691().specialForeignTaxCredit());
        assertThat(t2036.remainingForeignTax())
                .isEqualTo(Money.of("1275").minus(tax.t691().specialForeignTaxCredit()));
        assertThat(t2036.provincialForeignTaxCredit().isPositive()).isTrue();
    }

    private PersonalTax calculate(@Nullable Money foreignTaxDeducted) {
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
                        .foreignNonBusinessIncomeTaxDeducted(foreignTaxDeducted)
                        .sharesGainOrLoss(Money.of("500000"))
                        .giftsClaimed(Money.of("153000"))
                        .build()))
                .build();
        return Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(ALEX))
                .tax();
    }
}
