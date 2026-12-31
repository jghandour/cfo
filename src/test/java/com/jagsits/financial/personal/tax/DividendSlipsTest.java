package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PayerId;
import com.jagsits.financial.common.id.PersonId;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Each T5 and T3 slip is given back as its payer would fill it in, and the T1's lines are what the slips add up to:
 * lines 12000 and 12010 their taxable amounts (T5 boxes 25 and 11, T3 boxes 50 and 32), line 40425 their credits (T5
 * boxes 26 and 12, T3 boxes 51 and 39).
 */
class DividendSlipsTest implements WithAssertions {

    private static final PersonId ID = PersonId.of("p1");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final jakarta.validation.Validator validator = PersonalTaxEngineTestUtils.validator();

    @Test
    void eachSlipIsGrossedUpAndCreditedOnItsOwn() {
        var tax = tax(List.of(slip("bank", 10_000, 0), slip("holdco", 5_000, 20_000), slip("fund", 0, 3_000)));

        assertThat(tax.t5Slips())
                .extracting(T5SlipLines::payerId)
                .containsExactly(PayerId.of("bank"), PayerId.of("holdco"), PayerId.of("fund"));
        var holdco = tax.t5Slips().get(1);
        assertThat(holdco.eligibleDividends()).isEqualTo(Money.of(5_000));
        assertThat(holdco.taxableEligibleDividends()).isEqualByComparingTo(Money.of(6_900));
        assertThat(holdco.eligibleDividendTaxCredit()).isEqualByComparingTo(Money.of("1036.36"));
        assertThat(holdco.nonEligibleDividends()).isEqualTo(Money.of(20_000));
        assertThat(holdco.taxableNonEligibleDividends()).isEqualByComparingTo(Money.of(23_000));
        assertThat(tax.t3Slips()).isNull();
    }

    @Test
    void aTrustsDividendsComeOnItsT3() {
        var person =
                person(List.of(slip("holdco", 5_000, 0))).withT3Slips(List.of(t3Slip("family-trust", 5_000, 20_000)));

        var tax = calculator.calculate(request(person)).people().get(ID).tax();

        assertThat(tax.t3Slips()).extracting(T3SlipLines::payerId).containsExactly(PayerId.of("family-trust"));
        var trust = tax.t3Slips().getFirst();
        var holdco = tax.t5Slips().getFirst();
        assertThat(trust.taxableEligibleDividends()).isEqualByComparingTo(holdco.taxableEligibleDividends());
        assertThat(trust.eligibleDividendTaxCredit()).isEqualByComparingTo(holdco.eligibleDividendTaxCredit());
        assertThat(trust.taxableNonEligibleDividends()).isEqualByComparingTo(Money.of(23_000));
        assertThat(tax.taxableDividends()).isEqualByComparingTo(Money.of(6_900 * 2 + 23_000));
        assertThat(tax.nonEligibleTaxableDividends()).isEqualByComparingTo(Money.of(23_000));
        // Line 40425 as the Federal Worksheet's line 5 has it, the slips' boxes added: $1,036.36 twice and $2,076.92,
        // $4,149.64, a cent short of lines 6 to 8 on the lines' totals ($2,072.73 and $2,076.92), which are for
        // dividends no slip shows.
        assertThat(tax.federalDividendTaxCredit())
                .isEqualByComparingTo(holdco.eligibleDividendTaxCredit()
                        .plus(trust.eligibleDividendTaxCredit())
                        .plus(trust.nonEligibleDividendTaxCredit()));
        assertThat(tax.federalDividendTaxCredit()).isEqualByComparingTo(Money.of("4149.64"));
    }

    @Test
    void theT1sDividendLinesAreWhatTheSlipsAddUpTo() {
        var tax = tax(List.of(slip("bank", 10_000, 0), slip("holdco", 5_000, 20_000), slip("fund", 0, 3_000)));
        var slips = tax.t5Slips();

        Money taxableNonEligible =
                slips.stream().map(T5SlipLines::taxableNonEligibleDividends).collect(Money.summing());
        assertThat(tax.taxableDividends())
                .isEqualByComparingTo(slips.stream()
                        .map(s -> s.taxableEligibleDividends().plus(s.taxableNonEligibleDividends()))
                        .collect(Money.summing()));
        assertThat(tax.nonEligibleTaxableDividends()).isEqualByComparingTo(taxableNonEligible);
        assertThat(tax.federalDividendTaxCredit())
                .isEqualByComparingTo(slips.stream()
                        .map(s -> s.eligibleDividendTaxCredit().plus(s.nonEligibleDividendTaxCredit()))
                        .collect(Money.summing()));
    }

    @Test
    void splitIncomeIsWithinTheSlipsAndStillOnLine12000() {
        var person = person(List.of(slip("holdco", 5_000, 20_000)))
                .withT3Slips(List.of(t3Slip("family-trust", 0, 4_000)))
                .withSplitNonEligibleDividends(Money.of(22_000));

        var tax = calculator.calculate(request(person)).people().get(ID).tax();

        assertThat(tax.t5Slips()).hasSize(1);
        assertThat(tax.taxableDividends()).isEqualByComparingTo(Money.of(6_900 + 23_000 + 4_600));
        assertThat(tax.splitNonEligibleDividends()).isEqualByComparingTo(Money.of(22_000));
    }

    @Test
    void splitDividendsReportGrossLine40424FullLine40425AndT1206Lines() {
        // $1,000.01 eligible on T5, $500.00 split: gross-up $380.00, box 26 and line 40425 $207.27;
        // line 40424 / T1206 line 8 = 33% of $690.00 = $227.70; T1206 lines 20 & 21 = 6/11 of $190.00 = $103.64;
        // T1206 line 22 = $124.06; unusedDividendTaxCredit excludes the split credit ($103.63, not $207.27).
        var slip = T5Slip.builder()
                .payerId(PayerId.of("holdco"))
                .eligibleDividends(Money.of("1000.01"))
                .build();
        var person = person(List.of(slip)).withSplitEligibleDividends(Money.of(500));

        var tax = calculator.calculate(request(person)).people().get(ID).tax();

        assertThat(tax.t5Slips().getFirst().eligibleDividendTaxCredit()).isEqualByComparingTo(Money.of("207.27"));
        assertThat(tax.federalDividendTaxCredit()).isEqualByComparingTo(Money.of("207.27"));
        assertThat(tax.federalSplitIncomeTax()).isEqualByComparingTo(Money.of("227.70"));
        assertThat(tax.t1206().federalTaxOnSplitIncome()).isEqualByComparingTo(Money.of("227.70"));
        assertThat(tax.t1206().eligibleDividendTaxCredit()).isEqualByComparingTo(Money.of("103.64"));
        assertThat(tax.t1206().dividendTaxCredit()).isEqualByComparingTo(Money.of("103.64"));
        assertThat(tax.t1206().taxFloor()).isEqualByComparingTo(Money.of("124.06"));
        assertThat(tax.unusedDividendTaxCredit()).isEqualByComparingTo(Money.of("103.63"));
    }

    @Test
    void t5AndT3NonDividendBoxesRouteToTheirFormLines() {
        var t5 = T5Slip.builder()
                .payerId(PayerId.of("bank"))
                .interest(Money.of("1234.56"))
                .capitalGainsDividends(Money.of("2500.00"))
                .build();
        var t3 = T3Slip.builder()
                .payerId(PayerId.of("trust"))
                .capitalGains(Money.of("3000.00"))
                .otherIncome(Money.of("5000.00"))
                .qualifyingPensionIncome(Money.of("1800.00"))
                .build();
        var person = PersonalTaxRequest.Taxpayer.builder()
                .id(ID)
                .age(50)
                .t5Slips(List.of(t5))
                .t3Slips(List.of(t3))
                .build();

        var tax = calculator.calculate(request(person)).people().get(ID).tax();

        assertThat(tax.income().interestAndInvestmentIncome()).isEqualByComparingTo(Money.of("1234.56"));
        assertThat(tax.income().slipCapitalGains()).isEqualByComparingTo(Money.of("2500.00"));
        assertThat(tax.income().trustCapitalGains()).isEqualByComparingTo(Money.of("3000.00"));
        assertThat(tax.income().pensionIncome()).isEqualByComparingTo(Money.of("1800.00"));
        assertThat(tax.income().otherIncome()).isEqualByComparingTo(Money.of("3200.00"));
        // s. 104(27)(c): T3 box 31 qualifies for the pension income credit even under 65.
        assertThat(tax.federalCredits().pension()).isEqualByComparingTo(Money.of("1800.00"));
        assertThat(tax.t5Slips().getFirst().interest()).isEqualByComparingTo(Money.of("1234.56"));
        assertThat(tax.t5Slips().getFirst().capitalGainsDividends()).isEqualByComparingTo(Money.of("2500.00"));
        assertThat(tax.t3Slips().getFirst().capitalGains()).isEqualByComparingTo(Money.of("3000.00"));
        assertThat(tax.t3Slips().getFirst().otherIncome()).isEqualByComparingTo(Money.of("5000.00"));
        assertThat(tax.t3Slips().getFirst().qualifyingPensionIncome()).isEqualByComparingTo(Money.of("1800.00"));
    }

    @Test
    void t3Box31PastBox26IsRefused() {
        var bad = T3Slip.builder()
                .payerId(PayerId.of("trust"))
                .otherIncome(Money.of("1000.00"))
                .qualifyingPensionIncome(Money.of("1000.01"))
                .build();
        var person = PersonalTaxRequest.Taxpayer.builder()
                .id(ID)
                .age(50)
                .t3Slips(List.of(bad))
                .build();

        assertThatThrownBy(() -> calculator.calculate(request(person)))
                .isInstanceOf(com.jagsits.financial.common.validation.InvalidRequestException.class)
                .hasMessageContaining("people[0].t3Slips[0].qualifyingPensionIncome");
    }

    @Test
    void singleSlipWithSplitDividendsRoundsAtSlipLevel() {
        // 1 T5 slip $1,000.01 eligible -> box 25 = $1,380.01; $500.02 split ($690.03) + $499.99 regular ($689.99)
        // would sum to $1,380.02 if grossed up separately instead of matching box 25.
        var slip = T5Slip.builder()
                .payerId(PayerId.of("holdco"))
                .eligibleDividends(Money.of("1000.01"))
                .build();
        var person = person(List.of(slip)).withSplitEligibleDividends(Money.of("500.02"));

        var tax = calculator.calculate(request(person)).people().get(ID).tax();

        assertThat(tax.t5Slips().getFirst().taxableEligibleDividends()).isEqualByComparingTo(Money.of("1380.01"));
        assertThat(tax.taxableDividends()).isEqualByComparingTo(Money.of("1380.01"));
    }

    @Test
    void nullSlipBoxFailsValidationCleanlyWithoutNpe() {
        var bad =
                T3Slip.builder().payerId(PayerId.of("trust")).otherIncome(null).build();
        var person = PersonalTaxRequest.Taxpayer.builder()
                .id(ID)
                .age(50)
                .t3Slips(List.of(bad))
                .build();

        assertThat(validator.validate(request(person))).isNotEmpty();
    }

    /**
     * The guard on the projection's mapping (docs/architecture.md: in tests, not at run time): in every recorded
     * return, the slips' taxable amounts are line 12000's, so every dividend the lines hold came on a slip. Line 12010
     * is {@code @JsonIgnore}d, so no recorded response carries it to check against boxes 11 and 32 here; for
     * projections, ProjectionInvariantsChecks.eachReturnIsTheCalculators is the per-type guard (each return, its slips
     * included, is the calculator's on the same request).
     */
    @Test
    void everyRecordedReturnsDividendsCameOnItsSlips() throws IOException {
        var mismatches = new ArrayList<String>();
        int returns = 0;
        try (Stream<Path> files = Files.walk(Path.of("src/test/resources/scenarios"))) {
            for (var file : files.filter(f -> f.endsWith("response.json")).toList()) {
                var taxes = new ArrayList<JsonNode>();
                returns(Json.mapper().readTree(Files.readString(file)), taxes);
                for (var tax : taxes) {
                    returns++;
                    BigDecimal lines = tax.path("taxableDividends").decimalValue();
                    BigDecimal slips = BigDecimal.ZERO;
                    int count = 0;
                    for (var kind : List.of("t5Slips", "t3Slips")) {
                        for (var slip : tax.path(kind)) {
                            slips = slips.add(slip.path("taxableEligibleDividends")
                                            .decimalValue())
                                    .add(slip.path("taxableNonEligibleDividends")
                                            .decimalValue());
                            count++;
                        }
                    }
                    // Each figure is written to the cent: a cent a slip, and the line's own.
                    if (lines.subtract(slips)
                                    .abs()
                                    .compareTo(new BigDecimal("0.01").multiply(BigDecimal.valueOf(count + 1)))
                            > 0) {
                        mismatches.add(file + ": line 12000 " + lines + ", the slips' " + slips);
                    }
                }
            }
        }
        assertThat(returns).isPositive();
        assertThat(mismatches).isEmpty();
    }

    /** Each return in a response: an object with line 12000's taxable dividends. */
    private static void returns(JsonNode node, List<JsonNode> taxes) {
        if (node.isObject() && node.has("taxableDividends") && node.has("splitEligibleDividends")) {
            taxes.add(node);
        }
        for (var child : node) {
            returns(child, taxes);
        }
    }

    private PersonalTax tax(List<T5Slip> slips) {
        return calculator.calculate(request(person(slips))).people().get(ID).tax();
    }

    private static PersonalTaxRequest request(PersonalTaxRequest.Taxpayer person) {
        return PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(person))
                .build();
    }

    private static PersonalTaxRequest.Taxpayer person(List<T5Slip> slips) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(ID)
                .age(50)
                .t5Slips(slips)
                .build();
    }

    private static T5Slip slip(String payer, long eligible, long nonEligible) {
        return T5Slip.builder()
                .payerId(PayerId.of(payer))
                .eligibleDividends(Money.of(eligible))
                .nonEligibleDividends(Money.of(nonEligible))
                .build();
    }

    private static T3Slip t3Slip(String trust, long eligible, long nonEligible) {
        return T3Slip.builder()
                .payerId(PayerId.of(trust))
                .eligibleDividends(Money.of(eligible))
                .nonEligibleDividends(Money.of(nonEligible))
                .build();
    }
}
