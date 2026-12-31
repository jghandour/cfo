package com.jagsits.financial.corporate.tax.specification;

import com.jagsits.financial.common.specification.corporate.Amounts;
import com.jagsits.financial.common.specification.corporate.CorporateTaxCase;
import com.jagsits.financial.common.specification.corporate.CorporateTaxGroup;
import com.jagsits.financial.common.specification.corporate.CorporateTaxModel;
import com.jagsits.financial.common.specification.corporate.GripModel;
import com.jagsits.financial.common.specification.corporate.InvestmentIncomeModel;
import com.jagsits.financial.common.specification.corporate.PrecedingYearsModel;
import com.jagsits.financial.common.specification.corporate.ReassessmentModel;
import com.jagsits.financial.common.specification.corporate.WindUpModel;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** Worked by hand from s. 129(4), 89(1) and 248(1) "specified future tax consequence" before any engine ran. */
class ReassessmentModelTest implements WithAssertions {

    private static final CorporateTaxCase INTEREST = CorporateTaxCase.builder()
            .statements(CorporateTaxCase.Statements.builder()
                    .interest(new BigDecimal("30000"))
                    .build())
            .build();

    /**
     * $30,000 of interest, Ontario: Part I at 38% less the 10% abatement plus the 10⅔% refundable tax, 38⅔%, and the
     * province's 11.5%: $15,050.00; the non-eligible RDTOH 30⅔% × $30,000 = $9,200 (s. 129(4) (a)(i) and (ii) alike).
     * A $10,000 non-capital loss carried back to it leaves $20,000 taxable: $7,600 − $2,000 + the refundable tax's
     * $2,133.33 written $2,133, and Ontario's $2,300, $10,033 of tax, and an RDTOH of the least of 30⅔% × $30,000 and
     * 30⅔% × $20,000, $6,133.33 written $6,133: $3,067 less RDTOH and a balance $5,017 lower. The GRIP and Part III.1 don't move (there's no income at the
     * general rate either way).
     */
    @Test
    void aLossCarriedBackMovesTheRdtohAndTheBalance() {
        var reworked = INTEREST.toBuilder()
                .losses(CorporateTaxCase.Losses.builder()
                        .nonCapitalLosses(List.of(new CorporateTaxCase.ByYear(1, new BigDecimal("10000"))))
                        .nonCapitalLossesCarriedBack(new BigDecimal("10000"))
                        .build())
                .build();
        var lines = ReassessmentModel.of(
                ReassessmentModel.AsAssessed.builder()
                        .erdtoh(BigDecimal.ZERO)
                        .nerdtoh(new BigDecimal("9200"))
                        .refundFromErdtoh(BigDecimal.ZERO)
                        .refundFromNerdtoh(BigDecimal.ZERO)
                        .grip(BigDecimal.ZERO)
                        .partIII1Tax(BigDecimal.ZERO)
                        .balance(new BigDecimal("15050.00"))
                        .build(),
                CorporateTaxModel.file(reworked));
        assertThat(Amounts.cents(lines.nerdtoh())).isEqualTo("-3067.00");
        assertThat(Amounts.cents(lines.erdtoh())).isEqualTo("0.00");
        assertThat(Amounts.cents(lines.balance())).isEqualTo("-5017.00");
        assertThat(Amounts.cents(lines.grip())).isEqualTo("0.00");
        assertThat(Amounts.cents(lines.partIII1Tax())).isEqualTo("0.00");
    }

    /**
     * $600,000 of active business income alone: $500,000 at the small business rate, $100,000 at the general rate, so
     * the pool's D is 72% of $100,000, $72,000 (s. 89(1) "adjusted taxable income", "general rate factor" (d)), and the
     * $72,000 of eligible dividends it designates is within it. A $50,000 non-capital loss carried back to it leaves
     * $550,000 taxable, $50,000 at the general rate, but A is before that specified future tax consequence: the pool
     * stays $72,000 (line 590), nothing is designated past it and there's no Part III.1 tax; read after the loss, $36,000
     * would be, and $7,200 of Part III.1 tax.
     */
    @Test
    void aLossCarriedBackLeavesThePoolAndItsDesignation() {
        var reworked = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(new BigDecimal("600000"))
                        .build())
                .investmentIncome(InvestmentIncomeModel.Facts.builder()
                        .eligibleDividendsPaid(new BigDecimal("72000"))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .nonCapitalLosses(List.of(new CorporateTaxCase.ByYear(1, new BigDecimal("50000"))))
                        .nonCapitalLossesCarriedBack(new BigDecimal("50000"))
                        .build())
                .build();
        var t2 = CorporateTaxModel.file(reworked);
        assertThat(Amounts.cents(t2.taxableIncome().taxableIncome())).isEqualTo("550000.00");
        assertThat(Amounts.cents(t2.schedule53().grip())).isEqualTo("72000.00");
        assertThat(Amounts.cents(t2.schedule55().excessiveDesignation())).isEqualTo("0.00");
        assertThat(Amounts.cents(t2.schedule55().partIII1Tax())).isEqualTo("0.00");
    }

    /** The year as filed, assessed as it is: nothing changes. */
    @Test
    void theYearAsAssessedChangesNothing() {
        var t2 = CorporateTaxModel.file(INTEREST);
        assertThat(Amounts.cents(t2.refundableDividendTax().nerdtoh())).isEqualTo("9200.00");
        assertThat(Amounts.cents(ReassessmentModel.balance(t2))).isEqualTo("15050.00");
        var lines = ReassessmentModel.of(
                ReassessmentModel.AsAssessed.builder()
                        .erdtoh(BigDecimal.ZERO)
                        .nerdtoh(new BigDecimal("9200"))
                        .refundFromErdtoh(BigDecimal.ZERO)
                        .refundFromNerdtoh(BigDecimal.ZERO)
                        .grip(BigDecimal.ZERO)
                        .partIII1Tax(BigDecimal.ZERO)
                        .balance(new BigDecimal("15050.00"))
                        .build(),
                t2);
        assertThat(Amounts.cents(lines.balance())).isEqualTo("0.00");
        assertThat(Amounts.cents(lines.nerdtoh())).isEqualTo("0.00");
    }

    /**
     * Single preceding year (2025) with $600,000 business income, −$20,000 rental loss and $100,000 capital gains
     * ($50,000 taxable): before carry-back, taxable income $630,000, SBD $500,000, AII $30,000 ($50,000 − $20,000),
     * full rate taxable income $100,000, Part I $71,600, Ontario $30,950 (8.3% SBD in 2025), balance $102,550, NERDTOH
     * $9,200 (30⅔% × $30,000), GRIP $72,000. In 2026 the corporation winds up with a $100,000 capital loss on selling
     * investments ($100,000 value, $200,000 ACB) and carries $100,000 back to 2025: 2025 taxable income falls to $580,000,
     * AII to $0, full rate taxable income to $80,000, Part I to $57,000, Ontario to $25,200, balance to $82,200 (a
     * −$20,350 refund), NERDTOH to $0 (−$9,200), while 2025's own GRIP stays $72,000 (s. 89(1) A). In 2026, opening
     * NERDTOH drops to $0, wind-up cash rises by $20,350 ($50,000 → $70,350, payout $170,350), and Schedule 53 Part 2
     * line 500 takes 72% × ($100,000 − $80,000) = $14,400 off GRIP ($72,000 → $57,600).
     */
    @Test
    void windUpCapitalLossCarryBackReducesPriorTaxAndRdtohRaisesCashAndAdjustsGrip() {
        var year2025 = CorporateTaxGroup.builder()
                .members(List.of(CorporateTaxCase.builder()
                        .taxYearStart(LocalDate.parse("2025-01-01"))
                        .taxYearEnd(LocalDate.parse("2025-12-31"))
                        .statements(CorporateTaxCase.Statements.builder()
                                .businessIncome(new BigDecimal("600000"))
                                .rentalIncome(new BigDecimal("-20000"))
                                .capitalGains(new BigDecimal("100000"))
                                .build())
                        .build()))
                .build();
        var year2026 = CorporateTaxGroup.builder()
                .members(List.of(CorporateTaxCase.builder()
                        .taxYearStart(LocalDate.parse("2026-01-01"))
                        .taxYearEnd(LocalDate.parse("2026-12-31"))
                        .investmentIncome(InvestmentIncomeModel.Facts.builder()
                                .nerdtohPrior(new BigDecimal("9200"))
                                .build())
                        .generalRateIncomePool(GripModel.Facts.builder()
                                .gripPrior(new BigDecimal("72000"))
                                .build())
                        .losses(CorporateTaxCase.Losses.builder()
                                .capitalCarryBack(List.of(new BigDecimal("100000"), BigDecimal.ZERO, BigDecimal.ZERO))
                                .build())
                        .windUp(WindUpModel.Facts.builder()
                                .cash(new BigDecimal("50000"))
                                .investments(new BigDecimal("100000"))
                                .investmentsCostBase(new BigDecimal("200000"))
                                .paidUpCapital(new BigDecimal("10000"))
                                .build())
                        .build()))
                .precedingYears(List.of(year2025))
                .build();

        assertThat(year2026.refusals()).isEmpty();
        var filed = year2026.fileWithPrecedingYears();

        assertThat(filed.precedingYears()).hasSize(1);
        var notice2025 = filed.precedingYears().getFirst();
        assertThat(notice2025.year()).isEqualTo(2025);
        var lines2025 = notice2025.members().get(0);
        assertThat(Amounts.cents(lines2025.balance())).isEqualTo("-20350.00");
        assertThat(Amounts.cents(lines2025.nerdtoh())).isEqualTo("-9200.00");
        assertThat(Amounts.cents(lines2025.erdtoh())).isEqualTo("0.00");
        assertThat(Amounts.cents(lines2025.grip())).isEqualTo("0.00");

        var t2 = filed.returns().getFirst();
        assertThat(Amounts.cents(t2.refundableDividendTax().nerdtoh())).isEqualTo("0.00");
        assertThat(Amounts.cents(t2.refundableDividendTax().dividendRefund())).isEqualTo("0.00");
        assertThat(Amounts.cents(t2.schedule53().firstPreviousYear())).isEqualTo("14400.00");
        assertThat(Amounts.cents(t2.schedule53().futureTaxConsequences())).isEqualTo("14400.00");
        assertThat(Amounts.cents(t2.schedule53().grip())).isEqualTo("57600.00");
        assertThat(Amounts.cents(t2.windUp().paidOut())).isEqualTo("170350.00");
        assertThat(Amounts.cents(
                        filed.adjustedLossYear().members().getFirst().windUp().cash()))
                .isEqualTo("70350.00");
    }

    /**
     * Multi-year RDTOH cascade (s. 152(6)(c), (4.3), s. 129(1)(a), (4)): 2024 has $60,000 capital gains ($30,000 AII,
     * $15,050 tax, $9,200 NERDTOH); 2025 opens with $9,200 NERDTOH and pays $12,000 non-eligible dividends for a $4,600
     * dividend refund (leaving $4,600 NERDTOH for 2026). Carrying a $60,000 capital loss from 2026 back to 2024 wipes
     * 2024's tax (−$15,050) and NERDTOH (−$9,200); 2025's opening NERDTOH drops to $0, cancelling its $4,600 refund
     * (+$4,600 balance) and reducing the NERDTOH emerging from 2025 by $4,600. Net tax change across both years is
     * −$10,450; 2026 opens with $0 NERDTOH and gains $10,450 of wind-up cash ($10,000 → $20,450, payout $60,450).
     */
    @Test
    void multiYearRdtohCascadeNetsTaxChangesAndPropagatesToLossYear() {
        var year2024 = CorporateTaxGroup.builder()
                .members(List.of(CorporateTaxCase.builder()
                        .taxYearStart(LocalDate.parse("2024-01-01"))
                        .taxYearEnd(LocalDate.parse("2024-12-31"))
                        .statements(CorporateTaxCase.Statements.builder()
                                .capitalGains(new BigDecimal("60000"))
                                .build())
                        .build()))
                .build();
        var year2025 = CorporateTaxGroup.builder()
                .members(List.of(CorporateTaxCase.builder()
                        .taxYearStart(LocalDate.parse("2025-01-01"))
                        .taxYearEnd(LocalDate.parse("2025-12-31"))
                        .investmentIncome(InvestmentIncomeModel.Facts.builder()
                                .nerdtohPrior(new BigDecimal("9200"))
                                .taxableDividendsPaid(new BigDecimal("12000"))
                                .build())
                        .build()))
                .build();
        var year2026 = CorporateTaxGroup.builder()
                .members(List.of(CorporateTaxCase.builder()
                        .taxYearStart(LocalDate.parse("2026-01-01"))
                        .taxYearEnd(LocalDate.parse("2026-12-31"))
                        .investmentIncome(InvestmentIncomeModel.Facts.builder()
                                .nerdtohPrior(new BigDecimal("9200"))
                                .nonEligibleRefundPrior(new BigDecimal("4600"))
                                .build())
                        .losses(CorporateTaxCase.Losses.builder()
                                .capitalCarryBack(List.of(BigDecimal.ZERO, new BigDecimal("60000"), BigDecimal.ZERO))
                                .build())
                        .windUp(WindUpModel.Facts.builder()
                                .cash(new BigDecimal("10000"))
                                .investments(new BigDecimal("40000"))
                                .investmentsCostBase(new BigDecimal("100000"))
                                .paidUpCapital(new BigDecimal("10000"))
                                .build())
                        .build()))
                .precedingYears(List.of(year2024, year2025))
                .build();

        assertThat(year2026.refusals()).isEmpty();
        var filed = year2026.fileWithPrecedingYears();

        // Latest year first: 2025, then 2024.
        assertThat(filed.precedingYears())
                .extracting(PrecedingYearsModel.ReassessedYear::year)
                .containsExactly(2025, 2024);
        var lines2025 = filed.precedingYears().get(0).members().get(0);
        assertThat(Amounts.cents(lines2025.nerdtoh())).isEqualTo("-9200.00");
        assertThat(Amounts.cents(lines2025.refundFromNerdtoh())).isEqualTo("-4600.00");
        assertThat(Amounts.cents(lines2025.balance())).isEqualTo("4600.00");

        var lines2024 = filed.precedingYears().get(1).members().get(0);
        assertThat(Amounts.cents(lines2024.nerdtoh())).isEqualTo("-9200.00");
        assertThat(Amounts.cents(lines2024.refundFromNerdtoh())).isEqualTo("0.00");
        assertThat(Amounts.cents(lines2024.balance())).isEqualTo("-15050.00");

        var t2 = filed.returns().getFirst();
        assertThat(Amounts.cents(t2.refundableDividendTax().nerdtoh())).isEqualTo("0.00");
        assertThat(Amounts.cents(t2.windUp().paidOut())).isEqualTo("60450.00");
        assertThat(Amounts.cents(
                        filed.adjustedLossYear().members().getFirst().windUp().cash()))
                .isEqualTo("20450.00");
    }

    /**
     * Connected payer/holder Part IV cascade (s. 186(1)(b)): in 2025, subsidiary (member 0) realizes $60,000 capital
     * gains ($30,000 AII, $15,050 Part I + Ontario, $9,200 NERDTOH) and pays a $24,000 non-eligible dividend to its
     * connected parent (member 1), generating a $9,200 dividend refund (net balance $5,850) and $9,200 of Part IV tax
     * and NERDTOH for the parent. Carrying the subsidiary's $60,000 capital loss from 2026 back to 2025 eliminates the
     * subsidiary's tax and $9,200 dividend refund (balance −$5,850), which reduces the parent's 2025 Part IV tax and
     * NERDTOH by $9,200 and lowers the parent's 2026 opening NERDTOH from $9,200 to $0.
     */
    @Test
    void connectedPayerRefundDropCascadesToParentsPartIVAndOpeningRdtoh() {
        var sub2025 = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2025-01-01"))
                .taxYearEnd(LocalDate.parse("2025-12-31"))
                .statements(CorporateTaxCase.Statements.builder()
                        .capitalGains(new BigDecimal("60000"))
                        .build())
                .investmentIncome(InvestmentIncomeModel.Facts.builder()
                        .taxableDividendsPaid(new BigDecimal("24000"))
                        .build())
                .build();
        var parent2025 = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2025-01-01"))
                .taxYearEnd(LocalDate.parse("2025-12-31"))
                .dividendsReceived(List.of(CorporateTaxCase.DividendReceived.builder()
                        .amount(new BigDecimal("24000"))
                        .type(CorporateTaxCase.DividendType.NON_ELIGIBLE)
                        .connected(true)
                        .build()))
                .build();
        var year2025 = CorporateTaxGroup.builder()
                .members(List.of(sub2025, parent2025))
                .dividend(new CorporateTaxGroup.MemberDividend(0, 1, 0))
                .build();

        var sub2026 = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .statements(CorporateTaxCase.Statements.builder()
                        .capitalGains(new BigDecimal("-60000"))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .capitalCarryBack(List.of(new BigDecimal("60000"), BigDecimal.ZERO, BigDecimal.ZERO))
                        .build())
                .build();
        var parent2026 = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .investmentIncome(InvestmentIncomeModel.Facts.builder()
                        .nerdtohPrior(new BigDecimal("9200"))
                        .build())
                .build();
        var year2026 = CorporateTaxGroup.builder()
                .members(List.of(sub2026, parent2026))
                .precedingYears(List.of(year2025))
                .build();

        assertThat(year2026.refusals()).isEmpty();
        var filed = year2026.fileWithPrecedingYears();

        assertThat(filed.precedingYears()).hasSize(1);
        var members2025 = filed.precedingYears().getFirst().members();
        assertThat(members2025).containsOnlyKeys(0, 1);

        var subNotice = members2025.get(0);
        assertThat(Amounts.cents(subNotice.balance())).isEqualTo("-5850.00");
        assertThat(Amounts.cents(subNotice.nerdtoh())).isEqualTo("-9200.00");
        assertThat(Amounts.cents(subNotice.refundFromNerdtoh())).isEqualTo("-9200.00");

        var parentNotice = members2025.get(1);
        assertThat(Amounts.cents(parentNotice.balance())).isEqualTo("-9200.00");
        assertThat(Amounts.cents(parentNotice.nerdtoh())).isEqualTo("-9200.00");

        assertThat(Amounts.cents(filed.returns().get(1).refundableDividendTax().nerdtoh()))
                .isEqualTo("0.00");
    }

    /**
     * s. 111(3)(b)(ii): when a preceding year fixed an explicit capital loss claim that did not exhaust its earlier
     * deductible net capital losses, a later year's carry-back cannot be deducted; once earlier losses are exhausted,
     * the explicit claim rises by the carry-back.
     */
    @Test
    void section111Sub3bRequiresEarlierNetCapitalLossesExhaustedBeforeCarryBack() {
        var base2025 = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2025-01-01"))
                .taxYearEnd(LocalDate.parse("2025-12-31"))
                .statements(CorporateTaxCase.Statements.builder()
                        .capitalGains(new BigDecimal("60000"))
                        .build());
        var loss2026 = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .statements(CorporateTaxCase.Statements.builder()
                        .capitalGains(new BigDecimal("-10000"))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .capitalCarryBack(List.of(new BigDecimal("10000"), BigDecimal.ZERO, BigDecimal.ZERO))
                        .build())
                .build();

        // Earlier losses $20,000, explicit claim only $10,000 (not exhausted against $30,000 taxable gains): no change.
        var notExhausted = CorporateTaxGroup.builder()
                .members(List.of(loss2026))
                .precedingYears(List.of(CorporateTaxGroup.builder()
                        .members(List.of(base2025.losses(CorporateTaxCase.Losses.builder()
                                        .capitalLosses(new BigDecimal("20000"))
                                        .capitalLossClaim(new BigDecimal("10000"))
                                        .build())
                                .build()))
                        .build()))
                .build();
        var notExhaustedNotice = notExhausted
                .fileWithPrecedingYears()
                .precedingYears()
                .getFirst()
                .members()
                .get(0);
        assertThat(Amounts.cents(notExhaustedNotice.balance())).isEqualTo("0.00");

        // Earlier losses $20,000, explicit claim $20,000 (exhausted): $10,000 carry-back ($5,000 net) is deducted.
        var exhausted = CorporateTaxGroup.builder()
                .members(List.of(loss2026))
                .precedingYears(List.of(CorporateTaxGroup.builder()
                        .members(List.of(base2025.losses(CorporateTaxCase.Losses.builder()
                                        .capitalLosses(new BigDecimal("20000"))
                                        .capitalLossClaim(new BigDecimal("20000"))
                                        .build())
                                .build()))
                        .build()))
                .build();
        var exhaustedNotice = exhausted
                .fileWithPrecedingYears()
                .precedingYears()
                .getFirst()
                .members()
                .get(0);
        // $5,000 less taxable capital gain: Part I 38⅔% ($1,933) + Ontario 11.5% ($575) = $2,508 refund.
        assertThat(Amounts.cents(exhaustedNotice.balance())).isEqualTo("-2508.00");
    }

    /**
     * Refusals: carrying back past the corporation's own current-year capital loss (Schedule 4 line 210), carrying back
     * to a year in which the corporation did not file, or giving {@code generalRateIncomePool.priorYears} beside
     * {@code precedingYears}.
     */
    @Test
    void carryBackRefusalsCatchOverClaimMissingYearAndManualGripPriorYears() {
        var year2025 = CorporateTaxGroup.builder()
                .members(List.of(CorporateTaxCase.builder()
                        .taxYearStart(LocalDate.parse("2025-01-01"))
                        .taxYearEnd(LocalDate.parse("2025-12-31"))
                        .build()))
                .build();

        var overClaim = CorporateTaxGroup.builder()
                .members(List.of(CorporateTaxCase.builder()
                        .statements(CorporateTaxCase.Statements.builder()
                                .capitalGains(new BigDecimal("-10000"))
                                .build())
                        .losses(CorporateTaxCase.Losses.builder()
                                .capitalCarryBack(List.of(new BigDecimal("15000"), BigDecimal.ZERO, BigDecimal.ZERO))
                                .build())
                        .build()))
                .precedingYears(List.of(year2025))
                .build();
        assertThat(overClaim.refusals()).containsExactly("corporations[0]." + PrecedingYearsModel.CARRY_BACK);

        var missingYears = CorporateTaxGroup.builder()
                .members(List.of(CorporateTaxCase.builder()
                        .statements(CorporateTaxCase.Statements.builder()
                                .capitalGains(new BigDecimal("-20000"))
                                .build())
                        .losses(CorporateTaxCase.Losses.builder()
                                .capitalCarryBack(List.of(BigDecimal.ZERO, new BigDecimal("5000"), BigDecimal.ZERO))
                                .netCapitalCarryBack(List.of(BigDecimal.ZERO, BigDecimal.ZERO, new BigDecimal("2000")))
                                .build())
                        .build()))
                .precedingYears(List.of(year2025))
                .build();
        assertThat(missingYears.refusals())
                .containsExactly(
                        "corporations[0]." + PrecedingYearsModel.CAPITAL_LOSS_TO_SECOND_YEAR,
                        "corporations[0]." + PrecedingYearsModel.NET_CAPITAL_LOSS_TO_THIRD_YEAR);

        var memberNotFiled = CorporateTaxGroup.builder()
                .members(List.of(
                        CorporateTaxCase.builder().build(),
                        CorporateTaxCase.builder()
                                .statements(CorporateTaxCase.Statements.builder()
                                        .capitalGains(new BigDecimal("-10000"))
                                        .build())
                                .losses(CorporateTaxCase.Losses.builder()
                                        .capitalCarryBack(
                                                List.of(new BigDecimal("5000"), BigDecimal.ZERO, BigDecimal.ZERO))
                                        .build())
                                .build()))
                .precedingYears(List.of(year2025))
                .build();
        assertThat(PrecedingYearsModel.refusalsByMember(memberNotFiled))
                .containsOnlyKeys(1)
                .containsEntry(1, List.of(PrecedingYearsModel.CAPITAL_LOSS_TO_FIRST_YEAR));

        var manualPriorYears = CorporateTaxGroup.builder()
                .members(List.of(CorporateTaxCase.builder()
                        .generalRateIncomePool(GripModel.Facts.builder()
                                .priorYears(List.of(GripModel.PriorYear.builder()
                                        .taxableIncomeBefore(new BigDecimal("100000"))
                                        .smallBusinessIncomeBefore(BigDecimal.ZERO)
                                        .aggregateInvestmentIncomeBefore(BigDecimal.ZERO)
                                        .taxableIncomeAfter(new BigDecimal("90000"))
                                        .smallBusinessIncomeAfter(BigDecimal.ZERO)
                                        .aggregateInvestmentIncomeAfter(BigDecimal.ZERO)
                                        .build()))
                                .build())
                        .build()))
                .precedingYears(List.of(year2025))
                .build();
        assertThat(manualPriorYears.refusals())
                .containsExactly("corporations[0]." + PrecedingYearsModel.FUTURE_TAX_CONSEQUENCES);
    }

    /**
     * Intervening year filed by a subset of members (s. 129(4)): both members file in 2024 ($60,000 capital gains,
     * $9,200 NERDTOH each), only member 0 files in 2025 ($9,200 opening NERDTOH, $12,000 non-eligible dividend, $4,600
     * refund), and in 2026 both carry $60,000 back to 2024. Reassessing 2025 for member 0 alone must preserve member
     * 1's −$9,200 NERDTOH change from 2024 into 2026.
     */
    @Test
    void interveningYearWithSubsetOfMembersPreservesAbsentMembersRdtohChange() {
        var gain2024 = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2024-01-01"))
                .taxYearEnd(LocalDate.parse("2024-12-31"))
                .statements(CorporateTaxCase.Statements.builder()
                        .capitalGains(new BigDecimal("60000"))
                        .build())
                .build();
        var year2024 =
                CorporateTaxGroup.builder().members(List.of(gain2024, gain2024)).build();
        var year2025 = CorporateTaxGroup.builder()
                .members(List.of(CorporateTaxCase.builder()
                        .taxYearStart(LocalDate.parse("2025-01-01"))
                        .taxYearEnd(LocalDate.parse("2025-12-31"))
                        .investmentIncome(InvestmentIncomeModel.Facts.builder()
                                .nerdtohPrior(new BigDecimal("9200"))
                                .taxableDividendsPaid(new BigDecimal("12000"))
                                .build())
                        .build()))
                .build();
        var member0In2026 = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .statements(CorporateTaxCase.Statements.builder()
                        .capitalGains(new BigDecimal("-60000"))
                        .build())
                .investmentIncome(InvestmentIncomeModel.Facts.builder()
                        .nerdtohPrior(new BigDecimal("9200"))
                        .nonEligibleRefundPrior(new BigDecimal("4600"))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .capitalCarryBack(List.of(BigDecimal.ZERO, new BigDecimal("60000"), BigDecimal.ZERO))
                        .build())
                .build();
        var member1In2026 = CorporateTaxCase.builder()
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .statements(CorporateTaxCase.Statements.builder()
                        .capitalGains(new BigDecimal("-60000"))
                        .build())
                .investmentIncome(InvestmentIncomeModel.Facts.builder()
                        .nerdtohPrior(new BigDecimal("9200"))
                        .build())
                .losses(CorporateTaxCase.Losses.builder()
                        .capitalCarryBack(List.of(BigDecimal.ZERO, new BigDecimal("60000"), BigDecimal.ZERO))
                        .build())
                .build();
        var year2026 = CorporateTaxGroup.builder()
                .members(List.of(member0In2026, member1In2026))
                .precedingYears(List.of(year2024, year2025))
                .build();

        assertThat(year2026.refusals()).isEmpty();
        var filed = year2026.fileWithPrecedingYears();

        assertThat(filed.precedingYears())
                .extracting(PrecedingYearsModel.ReassessedYear::year)
                .containsExactly(2025, 2024);
        assertThat(filed.precedingYears().get(0).members()).containsOnlyKeys(0);
        assertThat(filed.precedingYears().get(1).members()).containsOnlyKeys(0, 1);

        assertThat(Amounts.cents(filed.returns().get(0).refundableDividendTax().nerdtoh()))
                .isEqualTo("0.00");
        assertThat(Amounts.cents(filed.returns().get(1).refundableDividendTax().nerdtoh()))
                .isEqualTo("0.00");
    }

    /**
     * s. 111(1)(a): 2027's $10,000 business loss carried back to 2026 (line 901), whose $30,000 of interest was taxed
     * $15,050.00 with a $9,200 NERDTOH (as {@link #aLossCarriedBackMovesTheRdtohAndTheBalance}): 2026's balance falls
     * $5,017 and its NERDTOH $3,067; 2027's loss is all carried back (line 180 nil).
     */
    @Test
    void aNonCapitalLossCarriedBackReassessesThePrecedingYear() {
        var filed = lossOf10000In2027(
                        null, List.of(), List.of(new BigDecimal("10000"), BigDecimal.ZERO, BigDecimal.ZERO))
                .fileWithPrecedingYears();
        var lines = filed.precedingYears().getFirst().members().get(0);
        assertThat(filed.precedingYears().getFirst().year()).isEqualTo(2026);
        assertThat(Amounts.cents(lines.balance())).isEqualTo("-5017.00");
        assertThat(Amounts.cents(lines.nerdtoh())).isEqualTo("-3067.00");
        var s4 = filed.returns().getFirst().schedule4();
        assertThat(Amounts.cents(s4.nonCapitalCarryBack1())).isEqualTo("10000.00");
        assertThat(Amounts.cents(s4.nonCapitalClosing())).isEqualTo("0.00");
    }

    /**
     * s. 111(3)(b)(i): 2026 claimed $2,000 of a $5,000 loss of 2023, so its earlier deductible loss isn't all deducted:
     * none of 2027's loss carried back is deductible there and the balance doesn't move.
     */
    @Test
    void aCarriedBackLossWaitsForTheEarlierYearsLosses() {
        var filed = lossOf10000In2027(
                        new BigDecimal("2000"),
                        List.of(new CorporateTaxCase.ByYear(3, new BigDecimal("5000"))),
                        List.of(new BigDecimal("10000"), BigDecimal.ZERO, BigDecimal.ZERO))
                .fileWithPrecedingYears();
        var lines = filed.precedingYears().getFirst().members().get(0);
        assertThat(Amounts.cents(lines.balance())).isEqualTo("0.00");
    }

    /**
     * Beside the preceding years a carry-back past what Schedule 4 grants is refused, not cut, in the engine's
     * convention's order (Schedule4.requested): 2027, the year's own business loss $3,000 and a subsidiary's $5,000
     * deemed of 2027, its winding-up commenced June 1, 2025; 2026 and 2025 given, each $30,000 of interest. Asked $6,000
     * to 2026 and $2,000 to 2025: 2026 (after the commencement) takes the subsidiary's $5,000 first and $1,000 of the
     * year's own, 2025 (before it) the own $2,000 left: all granted, none refused (the own loss first would have left
     * 2025 nothing and refused it). Asked $6,000 and $3,000: $1,000 past the own $2,000 left for 2025, refused.
     */
    @Test
    void aCarryBackPastTheConventionsGrantIsRefusedBesideThePrecedingYears() {
        var granted = deemedLossCarriedBack(List.of(new BigDecimal("6000"), new BigDecimal("2000"), BigDecimal.ZERO));
        assertThat(granted.refusals()).isEmpty();
        var s4 = granted.fileWithPrecedingYears().returns().getFirst().schedule4();
        assertThat(Amounts.cents(s4.nonCapitalCarryBack1())).isEqualTo("6000.00");
        assertThat(Amounts.cents(s4.nonCapitalCarryBack2())).isEqualTo("2000.00");
        assertThat(Amounts.cents(s4.nonCapitalClosing())).isEqualTo("0.00");

        var past = deemedLossCarriedBack(List.of(new BigDecimal("6000"), new BigDecimal("3000"), BigDecimal.ZERO));
        assertThat(past.refusals()).containsExactly("corporations[0]." + PrecedingYearsModel.CARRY_BACK);
    }

    private static CorporateTaxGroup deemedLossCarriedBack(List<BigDecimal> carryBack) {
        return CorporateTaxGroup.builder()
                .members(List.of(CorporateTaxCase.builder()
                        .taxYearStart(LocalDate.parse("2027-01-01"))
                        .taxYearEnd(LocalDate.parse("2027-12-31"))
                        .statements(CorporateTaxCase.Statements.builder()
                                .businessIncome(new BigDecimal("-3000"))
                                .build())
                        .losses(CorporateTaxCase.Losses.builder()
                                .nonCapitalTransferred(List.of(CorporateTaxCase.ByYear.builder()
                                        .yearsBefore(0)
                                        .amount(new BigDecimal("5000"))
                                        .build()))
                                .windingUpCommenced(LocalDate.parse("2025-06-01"))
                                .nonCapitalCarryBack(carryBack)
                                .build())
                        .build()))
                .precedingYears(List.of(interestIn2026(null, List.of()), interestIn(2025)))
                .build();
    }

    private static CorporateTaxGroup interestIn(int year) {
        return CorporateTaxGroup.builder()
                .members(List.of(INTEREST.toBuilder()
                        .taxYearStart(LocalDate.of(year, 1, 1))
                        .taxYearEnd(LocalDate.of(year, 12, 31))
                        .build()))
                .build();
    }

    private static CorporateTaxGroup interestIn2026(
            @org.jspecify.annotations.Nullable BigDecimal claim, List<CorporateTaxCase.ByYear> losses) {
        return CorporateTaxGroup.builder()
                .members(List.of(INTEREST.toBuilder()
                        .taxYearStart(LocalDate.parse("2026-01-01"))
                        .taxYearEnd(LocalDate.parse("2026-12-31"))
                        .losses(CorporateTaxCase.Losses.builder()
                                .nonCapitalLosses(losses)
                                .nonCapitalLossClaim(claim)
                                .build())
                        .build()))
                .build();
    }

    private static CorporateTaxGroup lossOf10000In2027(
            @org.jspecify.annotations.Nullable BigDecimal claim,
            List<CorporateTaxCase.ByYear> losses,
            List<BigDecimal> carryBack) {
        return CorporateTaxGroup.builder()
                .members(List.of(CorporateTaxCase.builder()
                        .taxYearStart(LocalDate.parse("2027-01-01"))
                        .taxYearEnd(LocalDate.parse("2027-12-31"))
                        .statements(CorporateTaxCase.Statements.builder()
                                .businessIncome(new BigDecimal("-10000"))
                                .build())
                        .losses(CorporateTaxCase.Losses.builder()
                                .nonCapitalCarryBack(carryBack)
                                .build())
                        .build()))
                .precedingYears(List.of(interestIn2026(claim, losses)))
                .build();
    }
}
