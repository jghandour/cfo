package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils.calculate;
import static com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils.tax;
import static com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils.withPeople;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PayerId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.math.RoundingMode;
import java.time.Year;
import java.util.List;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** The s. 20(12) deduction and the s. 126(1) credit claimed, given: the return files them as given. */
class ForeignTaxElectionsTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");

    private static PersonalTaxRequest.Taxpayer.TaxpayerBuilder person(PersonId id, String interest, String foreign) {
        return PersonalTaxRequest.Taxpayer.builder()
                .id(id)
                .province(Province.ON)
                .age(50)
                .interestAndInvestmentIncome(Money.of(interest))
                .foreignNonBusinessIncome(Money.of(foreign))
                .foreignNonBusinessTaxPaid(
                        Money.of(foreign).dividedBy(5).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
    }

    /** Each return with the claims it was chosen, given back: the same returns, a couple's and one alone. */
    @Test
    void claimsGivenAsChosenFileTheSame() {
        var couple = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.NOT_ELECTED)
                        .build())
                .people(List.of(
                        person(ALEX, "60000", "40000").build(),
                        person(SAM, "9000", "8000").build()))
                .build();
        var single = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(person(ALEX, "30000", "30000").build()))
                .build();
        for (var request : List.of(couple, single)) {
            var chosen = calculate(request);
            var given = calculate(withPeople(request, p -> {
                var tax = tax(chosen, p.getId());
                return p.toBuilder()
                        .foreignNonBusinessIncomeTaxDeducted(
                                Objects.requireNonNullElse(tax.foreignNonBusinessIncomeTaxDeducted(), Money.ZERO))
                        .foreignTaxCreditClaimed(tax.federalForeignTaxCredit())
                        .build();
            }));
            // The marginal rate's $100 more holds a given deduction where the rule would choose it again.
            request.getPeople()
                    .forEach(p -> assertThat(tax(given, p.getId()))
                            .usingRecursiveComparison()
                            .ignoringFields("marginalRate")
                            .isEqualTo(tax(chosen, p.getId())));
        }
    }

    /**
     * Less claimed than s. 126(1) allows: line 40500 is the claim, and the province's credit reads what s. 126(1)
     * allows (TA 2007 s. 21(2) D), so it is the same as with the credit in full.
     */
    @Test
    void creditClaimedBelowTheLimitIsTheLine() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(person(ALEX, "90000", "20000")
                        .foreignNonBusinessIncomeTaxDeducted(Money.ZERO)
                        .build()))
                .build();
        var full = tax(calculate(request), ALEX);
        var half = tax(
                calculate(withPeople(
                        request,
                        p -> p.toBuilder()
                                .foreignTaxCreditClaimed(Money.of("1000"))
                                .build())),
                ALEX);

        assertThat(full.federalForeignTaxCredit()).isGreaterThan(Money.of("1000"));
        assertThat(half.federalForeignTaxCredit()).isEqualTo(Money.of("1000"));
        assertThat(half.provincial().foreignTaxCredit())
                .isEqualTo(full.provincial().foreignTaxCredit());
    }

    /**
     * s. 20(11) on a 15% that is a half cent, worked by hand: $5,853.30 of foreign income, $1,112.12 of its tax. 15% is
     * $877.995; the deduction, the excess, $234.125, is written $234.13 (line 23200, half up), so net income on
     * $10,000 of interest is $9,765.87 and T2209 line 1 $1,112.12 − $234.13 = $877.99: a credit of $878.00 claimed is
     * past line 1 and refused, one of $877.99 is line 1 in full and unwarned.
     */
    @Test
    void foreignTaxDeductionOnAHalfCentIsWrittenHalfUp() {
        var alex = PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(50)
                .interestAndInvestmentIncome(Money.of("10000"))
                .foreignNonBusinessIncome(Money.of("5853.30"))
                .foreignNonBusinessTaxPaid(Money.of("1112.12"))
                .foreignNonBusinessIncomeTaxDeducted(Money.ZERO);
        var lineOne = calculate(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(alex.foreignTaxCreditClaimed(Money.of("877.99")).build()))
                .build());

        assertThat(tax(lineOne, ALEX).foreignTaxDeduction()).isEqualTo(Money.of("234.13"));
        assertThat(tax(lineOne, ALEX).netIncome()).isEqualTo(Money.of("9765.87"));
        assertThat(lineOne.warnings()).isEmpty();
        assertThatThrownBy(() -> calculate(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(
                                alex.foreignTaxCreditClaimed(Money.of("878.00")).build()))
                        .build()))
                .isInstanceOf(InvalidRequestException.class);
    }

    /** More claimed than s. 126(1) allows, short of T2209 line 1: taken to the limit with a warning. */
    @Test
    void creditClaimedPastTheLimitIsCutWithAWarning() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(person(ALEX, "20000", "20000")
                        .foreignNonBusinessIncomeTaxDeducted(Money.ZERO)
                        .build()))
                .build();
        var full = calculate(request);
        var past = calculate(withPeople(
                request,
                p -> p.toBuilder().foreignTaxCreditClaimed(Money.of("3000")).build()));
        var cut = calculate(withPeople(
                request,
                p -> p.toBuilder().foreignTaxCreditClaimed(Money.of("2000")).build()));

        assertThat(tax(past, ALEX)).isEqualTo(tax(full, ALEX));
        assertThat(past.warnings()).isEmpty();
        assertThat(tax(cut, ALEX)).isEqualTo(tax(full, ALEX));
        assertThat(cut.warnings())
                .extracting(Warning::code)
                .containsExactly(DefaultPersonalTaxCalculator.FOREIGN_TAX_CREDIT_PAST_THE_LIMIT);
    }

    /**
     * ITA s. 20(11) applies per property, not in aggregate: T5 A ($1,000 income, $300 tax -> $150 excess), T5 B ($1,000
     * income, $0 tax -> $0 excess), and T3 C ($2,000 income, $400 tax -> $100 excess) deduct $250 on line 23200 and
     * leave $450 creditable (aggregate 15% would have deducted only $100).
     */
    @Test
    void perPropertySection2011AppliesSeparatelyToEachSlip() {
        var alex = PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(50)
                .employmentIncome(Money.of("100000"))
                .t5Slips(List.of(
                        T5Slip.builder()
                                .payerId(PayerId.of("us-stock-a"))
                                .foreignIncome(Money.of("1000"))
                                .foreignTaxPaid(Money.of("300"))
                                .build(),
                        T5Slip.builder()
                                .payerId(PayerId.of("uk-bond-b"))
                                .foreignIncome(Money.of("1000"))
                                .foreignTaxPaid(Money.ZERO)
                                .build()))
                .t3Slips(List.of(T3Slip.builder()
                        .payerId(PayerId.of("trust-c"))
                        .foreignNonBusinessIncome(Money.of("2000"))
                        .foreignNonBusinessIncomeTaxPaid(Money.of("400"))
                        .build()))
                .foreignNonBusinessIncomeTaxDeducted(Money.ZERO);

        var response = calculate(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(alex.build()))
                .build());
        var t = tax(response, ALEX);

        assertThat(t.totalIncome()).isEqualTo(Money.of("104000"));
        assertThat(t.foreignTaxDeduction()).isEqualTo(Money.of("250"));
        assertThat(t.t2209()).isNotNull();
        assertThat(t.t2209().nonBusinessForeignTaxPaid()).isEqualTo(Money.of("450"));
        assertThat(t.t2209().netForeignNonBusinessIncome()).isEqualTo(Money.of("3750"));
        assertThat(t.t5Slips())
                .extracting(T5SlipLines::foreignIncome, T5SlipLines::foreignTaxPaid)
                .containsExactly(tuple(Money.of("1000"), Money.of("300")), tuple(Money.of("1000"), Money.ZERO));
        assertThat(t.t3Slips())
                .extracting(T3SlipLines::foreignNonBusinessIncome, T3SlipLines::foreignNonBusinessIncomeTaxPaid)
                .containsExactly(tuple(Money.of("2000"), Money.of("400")));
        assertThatThrownBy(() -> calculate(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(
                                alex.foreignTaxCreditClaimed(Money.of("450.01")).build()))
                        .build()))
                .isInstanceOf(InvalidRequestException.class);
    }

    /**
     * ITA ss. 4(1)(a), 4(3), 126(1)(b)(i): carrying charges applicable to foreign property reduce T2209 line 43300 and
     * the provincial foreign tax credit numerator (floored at zero), without changing net income or s. 20(11)'s 15%
     * gross threshold.
     */
    @Test
    void foreignCarryingChargesReduceNetForeignIncomeOnT2209() {
        var base = PersonalTaxRequest.Taxpayer.builder()
                .id(ALEX)
                .province(Province.ON)
                .age(50)
                .employmentIncome(Money.of("50000"))
                .interestAndInvestmentIncome(Money.of("10000"))
                .foreignNonBusinessIncome(Money.of("10000"))
                .foreignNonBusinessTaxPaid(Money.of("1500"))
                .carryingCharges(Money.of("4000"))
                .foreignNonBusinessIncomeTaxDeducted(Money.ZERO);

        var without = tax(
                calculate(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(base.build()))
                        .build()),
                ALEX);
        var withCharges = tax(
                calculate(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(
                                base.foreignCarryingCharges(Money.of("4000")).build()))
                        .build()),
                ALEX);

        assertThat(withCharges.netIncome()).isEqualTo(without.netIncome());
        assertThat(withCharges.foreignTaxDeduction()).isNull();
        assertThat(without.t2209()).isNotNull();
        assertThat(withCharges.t2209()).isNotNull();
        assertThat(without.t2209().netForeignNonBusinessIncome()).isEqualTo(Money.of("10000"));
        assertThat(withCharges.t2209().netForeignNonBusinessIncome()).isEqualTo(Money.of("6000"));
        assertThat(withCharges.federalForeignTaxCredit()).isLessThan(without.federalForeignTaxCredit());
    }

    /** {@code foreignCarryingCharges} is part of {@code carryingCharges} (line 22100), so past it is refused. */
    @Test
    void foreignCarryingChargesPastCarryingChargesIsRefused() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(ALEX)
                        .province(Province.ON)
                        .age(50)
                        .interestAndInvestmentIncome(Money.of("10000"))
                        .foreignNonBusinessIncome(Money.of("10000"))
                        .carryingCharges(Money.of("1000"))
                        .foreignCarryingCharges(Money.of("1000.01"))
                        .build()))
                .build();

        assertThatThrownBy(() -> calculate(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("foreignCarryingCharges");
    }
}
