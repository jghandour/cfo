package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PayerId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** The losses and the minimum tax carryover claimed (s. 111(1), s. 120.2(1)), given: the return files them as given. */
class LossClaimsTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final Year LOSS_YEAR = Year.of(2024);

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    private static PersonalTaxRequest.Taxpayer.TaxpayerBuilder alex() {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(50)
                .interestAndInvestmentIncome(Money.of("60000"))
                .sharesGainOrLoss(Money.of("20000"))
                .netCapitalLosses(Map.of(LOSS_YEAR, Money.of("15000")))
                .nonCapitalLosses(Map.of(LOSS_YEAR, Money.of("8000")))
                .minimumTaxCarriedForward(Map.of(Year.of(2024), Money.of("700")));
    }

    private PersonalTax tax(PersonalTaxRequest.Taxpayer person) {
        return tax(person, LawChanges.NONE);
    }

    private PersonalTax tax(PersonalTaxRequest.Taxpayer person, LawChanges lawChanges) {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .lawChanges(lawChanges)
                .people(List.of(person))
                .build();
        return Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(ALEX))
                .tax();
    }

    /** Each claim given as the rule chose it: the same return. */
    @Test
    void claimsGivenAsChosenFileTheSame() {
        var chosen = tax(alex().build());
        var given = tax(alex().netCapitalLossesClaimed(
                        Objects.requireNonNullElse(chosen.netCapitalLossDeduction(), Money.ZERO))
                .nonCapitalLossesClaimed(Objects.requireNonNullElse(chosen.nonCapitalLossDeduction(), Money.ZERO))
                .minimumTaxCarryoverClaimed(chosen.minimumTaxCarryoverApplied())
                .build());

        assertThat(chosen.netCapitalLossDeduction()).isEqualTo(Money.of("10000"));
        assertThat(given).isEqualTo(chosen);
    }

    /** Less claimed than the year can use: the line is the claim, the rest carried forward. */
    @Test
    void lessClaimedIsCarriedForward() {
        var chosen = tax(alex().build());
        var less = tax(alex().netCapitalLossesClaimed(Money.of("4000"))
                .nonCapitalLossesClaimed(Money.of("3000"))
                .build());

        assertThat(less.netCapitalLossDeduction()).isEqualTo(Money.of("4000"));
        assertThat(less.nonCapitalLossDeduction()).isEqualTo(Money.of("3000"));
        assertThat(less.netCapitalLosses())
                .isEqualTo(Map.of(
                        LOSS_YEAR, chosen.netCapitalLosses().get(LOSS_YEAR).plus(Money.of("6000"))));
        assertThat(less.nonCapitalLosses()).isEqualTo(Map.of(LOSS_YEAR, Money.of("5000")));
    }

    /**
     * s. 120.2(1)(b)(i): the carryover's room is the tax but for s. 120.4(2), the split dividends' credit taken off it.
     * Worked from the law: taxable income $40,000 (the split income deducted, s. 20(1)(ww)); federal tax 14% $5,600.00
     * less the basic personal amount's credit, 14% of $16,452, $2,303.28: $3,296.72; the split dividends grossed up 15%,
     * $3,338.45, their credit 9.0301%, $301.47; room $2,995.25, no minimum amount: line 40427 $2,995.25 of $9,731.61.
     * Line 42900 the tax on split income, 33% of $3,338.45: $1,101.69. ON428 line 61540 as the reference model has it.
     */
    @Test
    void carryoverLeavesTheSplitDividendsCreditInside() {
        var tax = tax(PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(40)
                .interestAndInvestmentIncome(Money.of("40000"))
                .t5Slips(List.of(T5Slip.builder()
                        .payerId(PayerId.of("payer"))
                        .eligibleDividends(Money.ZERO)
                        .nonEligibleDividends(Money.of("2903"))
                        .build()))
                .splitNonEligibleDividends(Money.of("2903"))
                .minimumTaxCarriedForward(Map.of(Year.of(2024), Money.of("9731.61")))
                .build());

        assertThat(tax.minimumTaxCarryoverApplied()).isEqualTo(Money.of("2995.25"));
        assertThat(tax.basicFederalTax()).isEqualTo(Money.of("1101.69"));
        assertThat(tax.provincial().minimumTaxCredit()).isEqualTo(Money.of("737.85"));
    }

    /**
     * Ontario's carryover credit (ON428 line 61540) is at most the basic personal income tax less what s. 19.1 deducts
     * (TA 2007 s. 15(1)(a)), the split dividends' credit too: 2026, $60,000 of interest, $60,000 of eligible
     * dividends of which $10,000 split, $5,000 carried in.
     */
    @Test
    void ontarioCarryoverLeavesTheSplitDividendsCreditInside() {
        var tax = tax(PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(40)
                .interestAndInvestmentIncome(Money.of("60000"))
                .t5Slips(List.of(T5Slip.builder()
                        .payerId(PayerId.of("payer"))
                        .eligibleDividends(Money.of("60000"))
                        .nonEligibleDividends(Money.ZERO)
                        .build()))
                .splitEligibleDividends(Money.of("10000"))
                .minimumTaxCarriedForward(Map.of(Year.of(2025), Money.of("5000")))
                .minimumTaxCarryoverClaimed(Money.of("5000"))
                .build());

        assertThat(tax.provincial().minimumTaxCredit()).isEqualTo(Money.of("1084.45"));
    }

    /**
     * A given line 25200 is deducted whole (s. 111(1)(a): no income limit; s. 111(3)(a)(i)): $10,000 claimed of
     * $50,000 carried in against $6,000 of interest leaves taxable income nil and $40,000 to carry forward.
     */
    @Test
    void nonCapitalLossesClaimedPastTheIncomeAreFiledWhole() {
        var tax = tax(PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(40)
                .interestAndInvestmentIncome(Money.of("6000"))
                .nonCapitalLosses(Map.of(LOSS_YEAR, Money.of("50000")))
                .nonCapitalLossesClaimed(Money.of("10000"))
                .build());

        assertThat(tax.findNonCapitalLossDeduction()).hasValue(Money.of("10000.00"));
        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.nonCapitalLosses()).isEqualTo(Map.of(LOSS_YEAR, Money.of("40000.00")));
    }

    /**
     * A given line 25300 is deducted up to the s. 3(b) amount (s. 111(1.1)(a)), the whole claim coming off the pool (s.
     * 111(3)(a)(i.1), "the amount that was claimed"): $20,000 of gains, $10,000 taxable, against $15,000 carried in
     * and $12,000 claimed leaves line 25300 $10,000, taxable income $60,000 + $10,000 − $10,000 = $60,000, and $3,000 to
     * carry forward.
     */
    @Test
    void netCapitalLossesClaimedPastTheGainsComeOffThePoolWhole() {
        var tax = tax(PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(50)
                .interestAndInvestmentIncome(Money.of("60000"))
                .sharesGainOrLoss(Money.of("20000"))
                .netCapitalLosses(Map.of(LOSS_YEAR, Money.of("15000")))
                .netCapitalLossesClaimed(Money.of("12000"))
                .build());

        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of("10000.00"));
        assertThat(tax.taxableIncome()).isEqualTo(Money.of("60000.00"));
        assertThat(tax.netCapitalLossesApplied()).isEqualTo(Map.of(LOSS_YEAR, Money.of("12000.00")));
        assertThat(tax.netCapitalLosses()).isEqualTo(Map.of(LOSS_YEAR, Money.of("3000.00")));
    }

    /**
     * A given line 25300 is cut at the s. 3(b) amount, not at net income (s. 111(1.1)(a)); what passes net income is a
     * non-capital loss of the year (s. 111(8): E(b) the amount deducted under (1)(b), F the s. 3(c) amount): $5,000 of
     * interest, an $8,000 rental loss and $10,000 of taxable gains make net income $7,000 and s. 3(c) $15,000; $12,000
     * claimed of $15,000 deducts $10,000, taxable income nil, the year's non-capital loss $8,000 + $10,000 − $15,000 =
     * $3,000, and $3,000 of net capital losses carried forward.
     */
    @Test
    void netCapitalLossesClaimedPastNetIncomeMakeANonCapitalLoss() {
        var tax = tax(PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(50)
                .interestAndInvestmentIncome(Money.of("5000"))
                .rentalIncome(Money.of("-8000"))
                .sharesGainOrLoss(Money.of("20000"))
                .netCapitalLosses(Map.of(LOSS_YEAR, Money.of("15000")))
                .netCapitalLossesClaimed(Money.of("12000"))
                .build());

        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of("10000.00"));
        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.nonCapitalLossForYear()).isEqualTo(Money.of("3000.00"));
        assertThat(tax.nonCapitalLosses()).isEqualTo(Map.of(Year.of(2026), Money.of("3000.00")));
        assertThat(tax.netCapitalLosses()).isEqualTo(Map.of(LOSS_YEAR, Money.of("3000.00")));
    }

    /**
     * In the year of death a given line 25300 is deducted whole: s. 111(2)(b) reads (1.1)(b) as the claim less what
     * (1.1)(a) needs and the capital gains deductions (none), so no cap; past net income a non-capital loss (s. 111(8)
     * E(b)). $5,000 of interest, no gains, $12,000 claimed of $15,000: line 25300 $12,000, taxable income nil, the
     * year's non-capital loss $12,000 − $5,000 = $7,000, $3,000 of net capital losses left.
     */
    @Test
    void netCapitalLossesClaimedInTheYearOfDeathAreDeductedWhole() {
        var tax = tax(PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(50)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .interestAndInvestmentIncome(Money.of("5000"))
                .netCapitalLosses(Map.of(LOSS_YEAR, Money.of("15000")))
                .netCapitalLossesClaimed(Money.of("12000"))
                .build());

        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of("12000.00"));
        assertThat(tax.taxableIncome()).isEqualTo(Money.ZERO);
        assertThat(tax.nonCapitalLossForYear()).isEqualTo(Money.of("7000.00"));
        assertThat(tax.netCapitalLosses()).isEqualTo(Map.of(LOSS_YEAR, Money.of("3000.00")));
    }

    /**
     * A claim takes the balances oldest first (s. 111(3)(b)(ii); T4037 ch. 5): $6,000 claimed of $4,000 from 2022 and
     * $11,000 from 2024 takes all of 2022's and $2,000 of 2024's, $9,000 of it left.
     */
    @Test
    void aClaimTakesTheOldestBalanceFirst() {
        var tax = tax(PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(50)
                .interestAndInvestmentIncome(Money.of("60000"))
                .sharesGainOrLoss(Money.of("20000"))
                .netCapitalLosses(Map.of(Year.of(2022), Money.of("4000"), LOSS_YEAR, Money.of("11000")))
                .netCapitalLossesClaimed(Money.of("6000"))
                .build());

        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of("6000.00"));
        assertThat(tax.netCapitalLossesApplied())
                .isEqualTo(Map.of(Year.of(2022), Money.of("4000.00"), LOSS_YEAR, Money.of("2000.00")));
        assertThat(tax.netCapitalLosses()).isEqualTo(Map.of(LOSS_YEAR, Money.of("9000.00")));
    }

    /**
     * Under a rate of three-quarters from 2026, a 2024 balance at one-half is claimed at the year's rate (s.
     * 111(1.1)(a), A × B/C): $1,000 is $1,500 there; $600 claimed takes $600 × 0.5 / 0.75 = $400 of it, $600 left at
     * one-half. The gains are $20,000 × 0.75 = $15,000, so the claim is deducted whole.
     */
    @Test
    void aBalanceIsClaimedAtTheYearsRate() {
        var threeQuarters = LawChanges.builder()
                .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                        .from(Year.of(2026))
                        .rate(Rate.of("0.75"))
                        .lowerRateUpTo(Money.ZERO)
                        .build())
                .build();
        var tax = tax(
                PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(50)
                        .interestAndInvestmentIncome(Money.of("60000"))
                        .sharesGainOrLoss(Money.of("20000"))
                        .netCapitalLosses(Map.of(LOSS_YEAR, Money.of("1000")))
                        .netCapitalLossesClaimed(Money.of("600"))
                        .build(),
                threeQuarters);
        var all = tax(
                PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(50)
                        .interestAndInvestmentIncome(Money.of("60000"))
                        .sharesGainOrLoss(Money.of("20000"))
                        .netCapitalLosses(Map.of(LOSS_YEAR, Money.of("1000")))
                        .build(),
                threeQuarters);

        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of("600.00"));
        assertThat(tax.netCapitalLossesApplied()).isEqualTo(Map.of(LOSS_YEAR, Money.of("400.00")));
        assertThat(tax.netCapitalLosses()).isEqualTo(Map.of(LOSS_YEAR, Money.of("600.00")));
        assertThat(all.netCapitalLossDeduction()).isEqualTo(Money.of("1500.00"));
        assertThat(all.netCapitalLosses()).isEmpty();
    }

    /**
     * In the year before a death, what the gains leave of the balances comes off other income at the loss years' own
     * rates (s. 111(2)(b)'s (1.1)(b); T4011 ch. 5: "readjust the loss that remains"). 2026 at one-half, three-quarters
     * from 2027: $1,000 from 2024 (one-half) and $3,000 from 2027 (a carry-back, three-quarters) are $1,000 + $2,000 at
     * 2026's rate. The $2,500 of taxable gains take the $1,000 and $1,500 of the year's rate from 2027's, which is
     * $2,250 of it ((a)); the $750 left is deducted as it is ((b)): line 25300 $3,250. With no gains all $4,000 is.
     */
    @Test
    void whatTheGainsLeaveInTheYearBeforeADeathIsDeductedAtTheLossYearsRate() {
        var threeQuarters = LawChanges.builder()
                .capitalGainsInclusion(LawChanges.CapitalGainsInclusion.builder()
                        .from(Year.of(2027))
                        .rate(Rate.of("0.75"))
                        .lowerRateUpTo(Money.ZERO)
                        .build())
                .build();
        var withGains = tax(dyingNextYear().sharesGainOrLoss(Money.of("5000")).build(), threeQuarters);
        var withoutGains = tax(dyingNextYear().build(), threeQuarters);

        assertThat(withGains.netCapitalLossDeduction()).isEqualTo(Money.of("3250.00"));
        assertThat(withGains.netCapitalLosses()).isEmpty();
        assertThat(withoutGains.netCapitalLossDeduction()).isEqualTo(Money.of("4000.00"));
        assertThat(tax(dyingNextYear().netCapitalLossesClaimed(Money.of("4000")).build(), threeQuarters)
                        .netCapitalLossDeduction())
                .isEqualTo(Money.of("4000.00"));
        assertThatThrownBy(() -> tax(
                        dyingNextYear()
                                .netCapitalLossesClaimed(Money.of("4000.01"))
                                .build(),
                        threeQuarters))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("netCapitalLossesClaimed");
    }

    private static PersonalTaxRequest.Taxpayer.TaxpayerBuilder dyingNextYear() {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(80)
                .diesNextYear(true)
                .interestAndInvestmentIncome(Money.of("60000"))
                .netCapitalLosses(Map.of(LOSS_YEAR, Money.of("1000"), Year.of(2027), Money.of("3000")));
    }

    /**
     * s. 111(1.1)(b), worked from the Act: Alex's $1,000 of 2026's taxable gains (half of $2,000) take $1,000 of the
     * 1984 balance at 2026's rate ((a): one-half both), and of the $4,000 left at its own rate the least of $2,000, the
     * $5,000 pre-1986 capital loss balance and the $4,000 comes off other income ((b)): line 25300 $3,000, taxable income
     * $31,000 less it, $28,000; the 1984 balance $2,000, next year's pre-1986 balance $5,000 less the $3,000 claimed of
     * the 1984 loss (s. 111(8) A's G), $2,000. Without the balance, line 25300 is the gains', $1,000.
     */
    @Test
    void pre1986BalanceDeductsUpToTwoThousandOffOtherIncome() {
        var response = response(withPre1986(Money.of("5000"), Map.of(Year.of(1984), Money.of("5000")))
                .build());
        var tax = Objects.requireNonNull(response.people().get(ALEX)).tax();

        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of("3000"));
        assertThat(tax.taxableIncome()).isEqualTo(Money.of("28000"));
        assertThat(tax.netCapitalLosses()).isEqualTo(Map.of(Year.of(1984), Money.of("2000")));
        assertThat(response.carriedForward().pre1986CapitalLossBalance()).isEqualTo(Map.of(ALEX, Money.of("2000")));
        assertThat(tax(withPre1986(Money.ZERO, Map.of(Year.of(1984), Money.of("5000")))
                                .build())
                        .netCapitalLossDeduction())
                .isEqualTo(Money.of("1000"));
    }

    /**
     * A claim given past what (a) and (b) deduct: $4,500 deducts $1,000 against the gains and $2,000 off other income,
     * and takes the whole $4,500 off the balance (s. 111(3)(a)(i.1)), leaving $500; next year's pre-1986 balance $5,000
     * less the $4,500 claimed of the 1984 loss, $500.
     */
    @Test
    void pre1986ClaimPastTheLimitTakesTheBalanceDeductingTheLimit() {
        var response = response(withPre1986(Money.of("5000"), Map.of(Year.of(1984), Money.of("5000")))
                .netCapitalLossesClaimed(Money.of("4500"))
                .build());
        var tax = Objects.requireNonNull(response.people().get(ALEX)).tax();

        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of("3000"));
        assertThat(tax.netCapitalLosses()).isEqualTo(Map.of(Year.of(1984), Money.of("500")));
        assertThat(response.carriedForward().pre1986CapitalLossBalance()).isEqualTo(Map.of(ALEX, Money.of("500")));
    }

    /**
     * T4037 ch. 5, Example 2's order: the gains take the oldest balance first (1984's $1,000), and (b)'s deduction off
     * other income, at most the $1,000 balance, comes of the next, 2010's: line 25300 $2,000, 2010's balance $4,000.
     * The pre-1986 balance is spent, $1,000 claimed of the 1984 loss: none next year.
     */
    @Test
    void pre1986DeductionComesOfTheLaterBalances() {
        var response = response(
                withPre1986(Money.of("1000"), Map.of(Year.of(1984), Money.of("1000"), Year.of(2010), Money.of("5000")))
                        .build());
        var tax = Objects.requireNonNull(response.people().get(ALEX)).tax();

        assertThat(tax.netCapitalLossDeduction()).isEqualTo(Money.of("2000"));
        assertThat(tax.netCapitalLosses()).isEqualTo(Map.of(Year.of(2010), Money.of("4000")));
        assertThat(response.carriedForward().pre1986CapitalLossBalance()).isEmpty();
    }

    /** $30,000 of interest and a $2,000 gain on shares in 2026, with the losses and the balance given. */
    private static PersonalTaxRequest.Taxpayer.TaxpayerBuilder withPre1986(Money balance, Map<Year, Money> losses) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(70)
                .interestAndInvestmentIncome(Money.of("30000"))
                .sharesGainOrLoss(Money.of("2000"))
                .netCapitalLosses(losses)
                .pre1986CapitalLossBalance(balance);
    }

    private PersonalTaxResponse response(PersonalTaxRequest.Taxpayer person) {
        return calculator.calculate(normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(person))
                .build()));
    }
}
