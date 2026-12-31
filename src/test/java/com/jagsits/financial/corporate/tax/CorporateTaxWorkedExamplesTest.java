package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.corporate.tax.CorporateTaxTestUtils.calculate;
import static com.jagsits.financial.corporate.tax.CorporateTaxTestUtils.request;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The corporate tax calculator at whole cases worked by hand from the law before the engine ran, each with its working,
 * where its reference model can't see them (docs/testing.md, Scenarios: the model's comparison is the other test of
 * every T2 line): next year's business limit ({@code nextYearBusinessLimit}, ITA s. 125(5.1)), a figure on no line of
 * this year's return, by next year's associated group and by this year's taxable capital. Each asserts the figures its
 * working gives.
 */
class CorporateTaxWorkedExamplesTest implements WithAssertions {

    private static CorporateTaxYear.CorporateTaxYearBuilder earning(String id, String group, String interest) {
        return CorporateTaxYear.builder()
                .id(CorporationId.of(id))
                .name(id)
                .associatedGroup(group)
                .businessLimitShare(Rate.of("0.5"))
                .investmentIncome(CorporateInvestmentIncome.builder()
                        .interest(money(interest))
                        .build());
    }

    private static Money nextYearBusinessLimit(CorporateTaxResponse response, String id) {
        return getRequired(response.corporations(), CorporationId.of(id)).nextYearBusinessLimit();
    }

    /**
     * Next year's business limit by next year's associated group (ITA s. 125(5.1)(b), (7) "adjusted aggregate investment
     * income"). Each corporation's 2026 interest is its adjusted aggregate investment income; no taxable capital.
     *
     * <ul>
     *   <li>Stays ($100,000), associated in 2026 with Closes ($60,000), is associated with no one in 2027 ({@code
     *       nextYear} with no group): its 2027 limit is ground by its own $100,000, $500,000 less 5 × ($100,000 −
     *       $50,000) = $250,000. Ground by its 2026 group's $160,000 it would be nil.
     *   <li>Closes ends with 2026 ({@code nextYear.closes}): no 2027, nil, and no part in Stays' group.
     *   <li>As This Year and Partner ($60,000 each) give no {@code nextYear}, so 2027's group is 2026's: their $120,000
     *       together grinds the limit to $500,000 − 5 × $70,000 = $150,000, each corporation's the group's.
     * </ul>
     */
    @Test
    void nextYearsLimitByNextYearsGroup() {
        var response = calculate(request(
                earning("stays", "family", "100000")
                        .nextYear(NextYear.builder().build())
                        .build(),
                earning("closes", "family", "60000")
                        .nextYear(NextYear.builder().closes(true).build())
                        .build(),
                earning("as-this-year", "pair", "60000").build(),
                earning("partner", "pair", "60000").build()));

        assertThat(nextYearBusinessLimit(response, "stays")).isEqualTo(money("250000"));
        assertThat(nextYearBusinessLimit(response, "closes")).isEqualTo(Money.ZERO);
        assertThat(nextYearBusinessLimit(response, "as-this-year")).isEqualTo(money("150000"));
        assertThat(nextYearBusinessLimit(response, "partner")).isEqualTo(money("150000"));
    }

    /**
     * The taxable capital grind (ITA s. 125(5.1)(a)) reads the taxable capital employed in Canada "for the preceding
     * taxation year": this year's limit the opening's, next year's this year's ({@code taxableCapital}; left out, the
     * opening's). The grind's bounds are $10,000,000 to $50,000,000. Neither corporation has income, so no tax and no
     * passive income grind.
     *
     * <ul>
     *   <li>Grown opened with $9,950,000 and has $10,391,520.55 this year: next year's limit is $500,000 less $500,000 ×
     *       $391,520.55 / $40,000,000 = $4,894.01, $495,105.99 (this year's on the opening's, $500,000).
     *   <li>Unchanged opened with $10,391,520.55 and gives none for this year: next year's limit is on the opening's, the
     *       same $495,105.99.
     * </ul>
     */
    @Test
    void nextYearsLimitGroundByThisYearsTaxableCapital() {
        var response = calculate(request(
                CorporateTaxYear.builder()
                        .id(CorporationId.of("grown"))
                        .name("Grown")
                        .taxableCapital(money("10391520.55"))
                        .opening(Opening.builder()
                                .taxableCapital(money("9950000"))
                                .build())
                        .build(),
                CorporateTaxYear.builder()
                        .id(CorporationId.of("unchanged"))
                        .name("Unchanged")
                        .opening(Opening.builder()
                                .taxableCapital(money("10391520.55"))
                                .build())
                        .build()));

        assertThat(nextYearBusinessLimit(response, "grown")).isEqualTo(money("495105.99"));
        assertThat(nextYearBusinessLimit(response, "unchanged")).isEqualTo(money("495105.99"));
    }

    /**
     * ITA s. 157(2.1)(a) and ON TA 2007 s. 116(5) 1.: a loss carry-back reducing current-year tax to $3,000 or less
     * must not flip federalInstalmentsRequired / provincialInstalmentsRequired to false or empty the instalment
     * schedule when the first instalment base exceeds $3,000, even when actualInstalments is omitted.
     */
    @Test
    void lossCarryBackDoesNotSuppressInstalmentsWhenActualInstalmentsOmitted() {
        var response = calculate(request(CorporateTaxYear.builder()
                .id(CorporationId.of("opco"))
                .name("OpCo")
                .activeBusinessIncome(money("150000"))
                .nonCapitalLossesCarriedBack(money("150000"))
                .opening(Opening.builder()
                        .taxableIncome(money("150000"))
                        .federalTax(money("10000"))
                        .provincialTax(money("5000"))
                        .build())
                .build()));

        var opco = getRequired(response.corporations(), CorporationId.of("opco"));
        assertThat(opco.federal().total()).isEqualTo(Money.ZERO);
        assertThat(opco.provincial().total()).isEqualTo(Money.ZERO);
        assertThat(opco.payments().federalInstalmentsRequired()).isTrue();
        assertThat(opco.payments().provincialInstalmentsRequired()).isTrue();
        assertThat(opco.payments().instalments()).isNotEmpty();
    }

    /**
     * ITA s. 185.1(2)(c): when the payer elects a sub-$0.50 separate taxable dividend ($0.40, which rounds to $0 on
     * Schedule 55 line 180), the connected corporate holder must still receive $0.40 as non-eligible and $0.40 less as
     * eligible so payer and holder agree.
     */
    @Test
    void subHalfDollarEligibleSeparateDividendAgreesBetweenPayerAndHolder() {
        var payerId = CorporationId.of("payer");
        var holderId = CorporationId.of("holder");
        var response = calculate(request(
                CorporateTaxYear.builder()
                        .id(payerId)
                        .name("Payer")
                        .dividendsPaid(com.jagsits.financial.common.Dividends.NONE.toBuilder()
                                .eligible(money("100.50"))
                                .build())
                        .excessiveDesignationElected(money("0.40"))
                        .opening(Opening.builder()
                                .notional(NotionalAccounts.of(NotionalAccounts.Given.builder()
                                        .grip(money("100"))
                                        .build()))
                                .build())
                        .build(),
                CorporateTaxYear.builder()
                        .id(holderId)
                        .name("Holder")
                        .dividendsReceived(java.util.List.of(TaxableDividendReceived.builder()
                                .fromCorporationId(payerId)
                                .dividends(com.jagsits.financial.common.Dividends.NONE.toBuilder()
                                        .eligible(money("100.50"))
                                        .build())
                                .build()))
                        .build()));

        var payer = getRequired(response.corporations(), payerId);
        var holder = getRequired(response.corporations(), holderId);
        assertThat(payer.schedule55().elected()).isEqualTo(Money.ZERO);
        assertThat(payer.separateDividend()).isEqualTo(money("0.40"));
        // Fixed: 100.50 - 0.40 = 100.10 -> rounds to $100 on Schedule 53; buggy: 100.50 -> $101.
        assertThat(holder.schedule53().eligibleDividendsReceived()).isEqualTo(money("100"));
        var asReceived = DividendsAsReceived.of(
                TaxableDividendReceived.builder()
                        .fromCorporationId(payerId)
                        .dividends(com.jagsits.financial.common.Dividends.NONE.toBuilder()
                                .eligible(money("100.50"))
                                .build())
                        .build(),
                CorporateTaxYear.builder().id(holderId).build(),
                java.time.Year.of(2026),
                payer,
                CorporateTaxYear.builder()
                        .id(payerId)
                        .dividendsPaid(com.jagsits.financial.common.Dividends.NONE.toBuilder()
                                .eligible(money("100.50"))
                                .build())
                        .excessiveDesignationElected(money("0.40"))
                        .build(),
                com.jagsits.financial.common.Fraction.of(23, 60));
        assertThat(asReceived.dividends().eligible()).isEqualTo(money("100.10"));
        assertThat(asReceived.dividends().nonEligible()).isEqualTo(money("0.40"));
    }

    /**
     * Transitive dependency chain {@code B -> C -> A}: B and A are both unsplit wind-ups while C is a non-wind-up
     * intermediate receiving a connected dividend from B and paying a dividend to A. Electing the splits must agree
     * with filing the elected splits explicitly (proving {@code allRoomsIndependentOfLeft} does not wrongly zero B's
     * payout when computing A's rooms).
     */
    @Test
    void transitiveWindUpDividendChainElectsSameSplitsAsExplicit() {
        var aId = CorporationId.of("corp-a");
        var bId = CorporationId.of("corp-b");
        var cId = CorporationId.of("corp-c");
        var elected = calculate(request(
                CorporateTaxYear.builder()
                        .id(bId)
                        .name("B")
                        .opening(Opening.builder()
                                .notional(NotionalAccounts.of(NotionalAccounts.Given.builder()
                                        .nonEligibleRdtoh(money("20000"))
                                        .build()))
                                .build())
                        .windUp(WindUpYear.builder()
                                .cash(money("50000"))
                                .paidUpCapital(Money.ZERO)
                                .build())
                        .dividendsPaid(com.jagsits.financial.common.Dividends.NONE.toBuilder()
                                .nonEligible(money("30000"))
                                .build())
                        .build(),
                CorporateTaxYear.builder()
                        .id(cId)
                        .name("C")
                        .dividendsReceived(java.util.List.of(TaxableDividendReceived.builder()
                                .fromCorporationId(bId)
                                .dividends(com.jagsits.financial.common.Dividends.NONE.toBuilder()
                                        .nonEligible(money("30000"))
                                        .build())
                                .build()))
                        .dividendsPaid(com.jagsits.financial.common.Dividends.NONE.toBuilder()
                                .nonEligible(money("20000"))
                                .build())
                        .build(),
                CorporateTaxYear.builder()
                        .id(aId)
                        .name("A")
                        .dividendsReceived(java.util.List.of(TaxableDividendReceived.builder()
                                .fromCorporationId(cId)
                                .dividends(com.jagsits.financial.common.Dividends.NONE.toBuilder()
                                        .nonEligible(money("20000"))
                                        .build())
                                .build()))
                        .windUp(WindUpYear.builder()
                                .cash(money("40000"))
                                .paidUpCapital(Money.ZERO)
                                .build())
                        .build()));

        var aTax = getRequired(elected.corporations(), aId);
        var bTax = getRequired(elected.corporations(), bId);
        assertThat(aTax.windUp()).isNotNull();
        assertThat(bTax.windUp()).isNotNull();
        assertThat(bTax.windUp().fundsDistributed()).isEqualTo(money("70000"));
        assertThat(aTax.windUp().fundsDistributed()).isGreaterThan(Money.ZERO);
    }

    /**
     * ITA s. 78(4): explicit {@code yearEnd} on {@link EarlierYearRemuneration} handles two taxation years ending in
     * the same calendar year (first ended 2026-03-31, second runs 2026-04-01 to 2026-12-31, paid 2026-10-01 — 184 days
     * after 2026-03-31, so deductible in the second 2026 taxation year).
     */
    @Test
    void earlierYearRemunerationExplicitYearEndHandlesTwoTaxYearsInSameCalendarYear() {
        var response = calculate(CorporateTaxRequest.builder()
                .year(java.time.Year.of(2026))
                .corporations(java.util.List.of(CorporateTaxYear.builder()
                        .id(CorporationId.of("opco"))
                        .name("OpCo")
                        .taxYearStart(java.time.LocalDate.parse("2026-04-01"))
                        .taxYearEnd(java.time.LocalDate.parse("2026-12-31"))
                        .activeBusinessIncome(money("50000"))
                        .earlierYearsRemunerationPaid(java.util.List.of(EarlierYearRemuneration.builder()
                                .year(java.time.Year.of(2026))
                                .yearEnd(java.time.LocalDate.parse("2026-03-31"))
                                .amount(money("10000"))
                                .paymentDate(java.time.LocalDate.parse("2026-10-01"))
                                .build()))
                        .build()))
                .build());

        var opco = getRequired(response.corporations(), CorporationId.of("opco"));
        assertThat(opco.schedule1().otherDeductions()).isEqualTo(money("10000"));
        assertThat(opco.taxableIncome()).isEqualTo(money("40000"));
    }
}
