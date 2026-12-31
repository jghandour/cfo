package com.jagsits.financial.personal.benefit.credit;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.personal.benefit.credit.SalesTaxCreditsTestUtils.calculate;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.MonthPeriod;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Child;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Residence;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.CreditMonth;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.PaidTo;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import org.assertj.core.api.ListAssert;
import org.assertj.core.api.WithAssertions;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;

/**
 * The sales tax credits at whole cases worked by hand from the law before the engine ran, each with its working: the
 * Canada Groceries and Essentials Benefit (ITA s. 122.5, its January 2026 additional payment s. 122.5(3.004)) and the
 * Ontario trillium benefit's credits (Taxation Act, 2007 ss. 103.2 to 103.14), across a death, a departure, a birth, a
 * union, shared custody and who of a couple the province pays. Each asserts the figures its working gives. Ontario; the
 * benefit year's own amounts (benefits/credit) unless a case says otherwise. A monthly payment is the running total at
 * the cent less what was paid before it (docs/model/conventions.md, Splitting an amount at the cent).
 */
class SalesTaxCreditWorkedExamplesTest implements WithAssertions {

    private static SalesTaxCreditsRequest.SalesTaxCreditsRequestBuilder benefitYear(int year) {
        return SalesTaxCreditsRequest.builder().benefitYear(BenefitYear.starting(Year.of(year)));
    }

    private static Person.PersonBuilder person(String birthDate, String netIncome) {
        return Person.builder().birthDate(day(birthDate)).netIncome(money(netIncome));
    }

    private static Child.ChildBuilder child(String birthDate) {
        return Child.builder().birthDate(day(birthDate));
    }

    private static MonthPeriod months(String from, String to) {
        return MonthPeriod.builder()
                .from(YearMonth.parse(from))
                .to(YearMonth.parse(to))
                .build();
    }

    private static MonthPeriod monthsFrom(String from) {
        return MonthPeriod.builder().from(YearMonth.parse(from)).build();
    }

    private static Residence rent(String rent) {
        return Residence.builder().rent(money(rent)).build();
    }

    private static CreditMonth month(SalesTaxCreditsResponse response, String month) {
        return response.months().stream()
                .filter(m -> m.month().equals(YearMonth.parse(month)))
                .findFirst()
                .orElseThrow();
    }

    /** What the benefit year pays: the groceries and essentials benefit and the provincial benefit. */
    private void assertPaid(SalesTaxCreditsResponse response, String groceries, String provincial) {
        assertThat(response.paid())
                .isEqualTo(SalesTaxCredits.builder()
                        .groceriesAndEssentials(money(groceries))
                        .provincialBenefit(money(provincial))
                        .build());
    }

    /** Each month that pays the groceries and essentials benefit: the month and what it pays. */
    private ListAssert<Tuple> assertGroceriesPaid(SalesTaxCreditsResponse response) {
        return assertThat(response.months().stream()
                .filter(m -> !m.groceriesAndEssentials().paid().equals(Money.ZERO))
                .map(m -> tuple(m.month(), m.groceriesAndEssentials().paid()))
                .toList());
    }

    /** Each month with a January 2026 additional payment (s. 122.5(3.004)): the month and the payment. */
    private ListAssert<Tuple> assertAdditionalPayments(SalesTaxCreditsResponse response) {
        return assertThat(response.months().stream()
                .filter(m -> m.groceriesAndEssentials()
                        .findAdditionalPayment()
                        .filter(amount -> !amount.equals(Money.ZERO))
                        .isPresent())
                .map(m -> tuple(
                        m.month(),
                        m.groceriesAndEssentials().findAdditionalPayment().orElseThrow()))
                .toList());
    }

    private Tuple paid(String month, String amount) {
        return tuple(YearMonth.parse(month), money(amount));
    }

    /** Each month that pays the provincial benefit: the month, what it pays the individual and their spouse. */
    private ListAssert<Tuple> assertProvincialPaid(SalesTaxCreditsResponse response) {
        return assertThat(response.months().stream()
                .filter(m -> !m.provincialBenefit().paid().equals(Money.ZERO)
                        || !m.provincialBenefit().paidToSpouse().equals(Money.ZERO))
                .map(m -> tuple(
                        m.month(),
                        m.provincialBenefit().paid(),
                        m.provincialBenefit().paidToSpouse()))
                .toList());
    }

    private Tuple provincial(String month, String individual, String spouse) {
        return tuple(YearMonth.parse(month), money(individual), money(spouse));
    }

    /** Each month: the children counted, the groceries benefit's and the provincial sales tax credit's year. */
    private ListAssert<Tuple> assertYearsAmounts(SalesTaxCreditsResponse response) {
        return assertThat(response.months().stream()
                .map(m -> tuple(
                        m.month(),
                        m.children(),
                        m.groceriesAndEssentials().annual(),
                        m.provincialSalesTaxCredit().annual()))
                .toList());
    }

    private Tuple amounts(String month, int children, String groceries, String salesTaxCredit) {
        return tuple(YearMonth.parse(month), children, money(groceries), money(salesTaxCredit));
    }

    // The January 2026 additional payment: ITA s. 122.5(3.004), (3.05), (4.4)

    /**
     * Benefit year 2025 (its amounts: s. 122.5(3)'s $349, the supplement's $184 at 2% over $11,337, 5% over $45,521;
     * Ontario's $371 a person, 4% over $28,506). Alex, single, no child, income $24,716.21. The quarter: A = $349 + the
     * lesser of $184 and 2% × $13,379.21 = $267.58, $533; $133.25 in July, October, January and April. January 2026
     * ((3.004), (4.4)): 0.25 × (A − B) − C, A = $1,047 + the lesser of $552 and 6% × $13,379.21 = $802.75, $1,599, B
     * nil, C January's (3) amount $133.25: $399.75 − $133.25 = $266.50. January pays $399.75. The year $799.50.
     * Ontario's sales tax credit $371, over 2024 base year's $360 single-payment limit (Taxation Act, 2007 s. 103.3(3),
     * O. Reg. 468/11 s. 2), paid monthly ($30.92, $30.91, $30.92, ... by running-total cent rounding).
     */
    @Test
    void januarysAdditionalPaymentIsLessItsQuarter() {
        var response = calculate(benefitYear(2025)
                .individual(person("1990-01-01", "24716.21").build())
                .build());

        assertGroceriesPaid(response)
                .containsExactly(
                        paid("2025-07", "133.25"),
                        paid("2025-10", "133.25"),
                        paid("2026-01", "399.75"),
                        paid("2026-04", "133.25"));
        assertAdditionalPayments(response).containsExactly(paid("2026-01", "266.50"));
        assertProvincialPaid(response)
                .containsExactly(
                        provincial("2025-07", "30.92", "0"),
                        provincial("2025-08", "30.91", "0"),
                        provincial("2025-09", "30.92", "0"),
                        provincial("2025-10", "30.92", "0"),
                        provincial("2025-11", "30.91", "0"),
                        provincial("2025-12", "30.92", "0"),
                        provincial("2026-01", "30.92", "0"),
                        provincial("2026-02", "30.91", "0"),
                        provincial("2026-03", "30.92", "0"),
                        provincial("2026-04", "30.92", "0"),
                        provincial("2026-05", "30.91", "0"),
                        provincial("2026-06", "30.92", "0"));
        assertPaid(response, "799.50", "371");
    }

    /**
     * Benefit year 2025. Alex, single, income $55,000 ($9,479 over $45,521), with Jo, born 2006-12-10, Alex's eligible
     * dependant for 2024, 19 from 2025-12-10 (Interpretation Act s. 30). July and October: A = $349 + $349 + $184 =
     * $882, less 5% × $9,479 = $473.95: $408.05 a year, $102.0125 a quarter, over $50. January: Jo no qualified
     * dependant; A = $349 + $184 = $533, $14.7625 a quarter, under $50, as April's is expected to be: (3.2) deems both
     * paid in January, $29.525. (3.004): 0.25 × ($1,599 − $1,421.85) = $44.2875, C January's own (3) quarter, $14.7625
     * (April's is deemed paid in January by (3.2), not by (3); settled by two independent readers): $29.525. By the
     * running total July $102.01, October $102.02, January $263.075 → $263.08 less $204.03, $59.05 (the additional
     * payment $29.53); April nil. Ontario nil.
     */
    @Test
    void januarysAdditionalPaymentIsLessOnlyItsOwnQuarterWhenAprilsIsAdvanced() {
        var response = calculate(benefitYear(2025)
                .individual(person("1980-01-01", "55000")
                        .marriedOrParentSince(day("2006-12-10"))
                        .children(List.of(child("2006-12-10").build()))
                        .build())
                .build());

        assertGroceriesPaid(response)
                .containsExactly(paid("2025-07", "102.01"), paid("2025-10", "102.02"), paid("2026-01", "59.05"));
        assertAdditionalPayments(response).containsExactly(paid("2026-01", "29.53"));
        assertPaid(response, "263.08", "0");
    }

    /**
     * Benefit year 2025. Alex, single, income $60,000 ($14,479 over $45,521), with Kim, born 2015-01-01, Alex's eligible
     * dependant. The quarter: $882 − $723.95 = $158.05 a year, $39.5125 a quarter, under $50 and the later ones too: the
     * year paid in July ((3.1), (3.2)). January ((3.004)): 0.25 × ($2,646 − $2,171.85) = $118.5375; C is nil, (3.2)
     * deeming January's quarter "not to have been paid" in January (two independent readers). By the running total
     * January pays $276.59 less $158.05, $118.54. Ontario nil.
     */
    @Test
    void januarysAdditionalPaymentIsWholeAfterTheJulyAdvance() {
        var response = calculate(benefitYear(2025)
                .individual(person("1985-01-01", "60000")
                        .marriedOrParentSince(day("2015-01-01"))
                        .children(List.of(child("2015-01-01").build()))
                        .build())
                .build());

        assertGroceriesPaid(response).containsExactly(paid("2025-07", "158.05"), paid("2026-01", "118.54"));
        assertAdditionalPayments(response).containsExactly(paid("2026-01", "118.54"));
        assertPaid(response, "276.59", "0");
    }

    /**
     * Benefit year 2025. Alex, single, income $24,716.21, dies 2025-12-10. July and October: $133.25 each. January 2026:
     * Alex "died before the specified month" (s. 122.5(2)(a)): no quarter and no additional payment ((3.004)); April
     * nothing. The year $266.50. Ontario's sales tax credit (s. 103.8(2) para. 2): July to December $371 ÷ 12; six
     * months, $185.50, one payment in July (s. 103.3(3) para. 3; O. Reg. 468/11 s. 2 para. 2).
     */
    @Test
    void aDeathBeforeJanuaryLeavesNoAdditionalPayment() {
        var response = calculate(benefitYear(2025)
                .individual(
                        person("1990-01-01", "24716.21").died(day("2025-12-10")).build())
                .build());

        assertGroceriesPaid(response).containsExactly(paid("2025-07", "133.25"), paid("2025-10", "133.25"));
        assertAdditionalPayments(response).isEmpty();
        assertProvincialPaid(response).containsExactly(provincial("2025-07", "185.50", "0"));
        assertPaid(response, "266.50", "185.50");
    }

    /**
     * Benefit year 2025. Alex, single, income $24,716.21, leaves Canada on 2025-12-15. July and October: $133.25 each.
     * January: a non-resident at its beginning (s. 122.5(2)(c)): no quarter, no additional payment; April nothing. The
     * year $266.50. Ontario: resident at the beginning of July to December (s. 103.8(2) para. 1): $185.50, in July.
     */
    @Test
    void aDepartureBeforeJanuaryLeavesNoAdditionalPayment() {
        var response = calculate(benefitYear(2025)
                .individual(person("1990-01-01", "24716.21")
                        .leftCanada(day("2025-12-15"))
                        .build())
                .build());

        assertGroceriesPaid(response).containsExactly(paid("2025-07", "133.25"), paid("2025-10", "133.25"));
        assertAdditionalPayments(response).isEmpty();
        assertProvincialPaid(response).containsExactly(provincial("2025-07", "185.50", "0"));
        assertPaid(response, "266.50", "185.50");
    }

    /**
     * Benefit year 2025. Alex, born 2007-01-01, single, income $10,000. An eligible individual "has, before the specified
     * month, attained the age of 19 years" (s. 122.5(1)), attained at the first instant of the birthday (Interpretation
     * Act s. 30): not in July, October, nor January (19 on its 1st, in it), so no additional payment. April: A = $349,
     * $87.25. Ontario (s. 103.8(2) para. 2): February to June, $371 ÷ 12 a month, $154.58, paid at once in February.
     */
    @Test
    void nineteenOnTheFirstOfJanuaryIsNotNineteenBeforeIt() {
        var response = calculate(benefitYear(2025)
                .individual(person("2007-01-01", "10000").build())
                .build());

        assertGroceriesPaid(response).containsExactly(paid("2026-04", "87.25"));
        assertAdditionalPayments(response).isEmpty();
        assertProvincialPaid(response).containsExactly(provincial("2026-02", "154.58", "0"));
        assertPaid(response, "87.25", "154.58");
    }

    /**
     * Benefit year 2025. Alex, single, income $55,000 ($9,479 over $45,521), shares custody of Kim, Alex's eligible
     * dependant, all year. The quarter (s. 122.5(3.01)): ½ × ($882 − $473.95 + $533 − $473.95) = $233.55 a year,
     * $58.3875. January ((3.05)): with Kim 0.25 × ($2,646 − $1,421.85) − $58.3875 = $247.65; without, $44.2875 −
     * $58.3875, nil (s. 257); ½ × $247.65 = $123.825 (each floored before they are added; two independent readers).
     * By the running total July $58.39, October $58.39, January $298.9875 → $298.99 less $116.78, $182.21 (the
     * additional payment $123.83), April $58.39; the year $357.38. Ontario nil.
     */
    @Test
    void aSharedCustodyParentsAdditionalPaymentHalvesEachFlooredAmount() {
        var response = calculate(benefitYear(2025)
                .individual(person("1985-01-01", "55000")
                        .marriedOrParentSince(day("2015-01-01"))
                        .children(List.of(child("2015-01-01")
                                .sharedCustody(List.of(monthsFrom("2025-07")))
                                .build()))
                        .build())
                .build());

        assertGroceriesPaid(response)
                .containsExactly(
                        paid("2025-07", "58.39"),
                        paid("2025-10", "58.39"),
                        paid("2026-01", "182.21"),
                        paid("2026-04", "58.39"));
        assertAdditionalPayments(response).containsExactly(paid("2026-01", "123.83"));
        assertPaid(response, "357.38", "0");
    }

    /**
     * Benefit year 2025. Alex, income $24,716.21, begins living common-law with Sam ($30,000) on 2025-10-15. July and
     * October: no qualified relation, $133.25 each. January: Sam is, so the adjusted income is $54,716.21 ($9,195.21 over
     * $45,521). (3): ¼ × ($698 − $459.7605) = $59.5599. (3.004): 0.25 × ($2,094 − $1,379.2815) − $59.5599 = $119.1197.
     * January pays $178.68 (the additional payment $119.12); April $59.56 ($504.7395 − $445.1796 by the running
     * total). The year $504.74. Ontario (s. 103.8(3)): July to October single, $371 a year; from November $742 − 4% ×
     * ($54,716.21 − $35,632), nil: four months, $123.67, paid in July.
     */
    @Test
    void aUnionAfterTheBaseYearCountsTheSpousesIncomeFromItsMonth() {
        var response = calculate(benefitYear(2025)
                .individual(person("1990-01-01", "24716.21").build())
                .spouse(person("1990-06-01", "30000").build())
                .cohabitingFrom(day("2025-10-15"))
                .build());

        assertGroceriesPaid(response)
                .containsExactly(
                        paid("2025-07", "133.25"),
                        paid("2025-10", "133.25"),
                        paid("2026-01", "178.68"),
                        paid("2026-04", "59.56"));
        assertAdditionalPayments(response).containsExactly(paid("2026-01", "119.12"));
        assertProvincialPaid(response).containsExactly(provincial("2025-07", "123.67", "0"));
        assertPaid(response, "504.74", "123.67");
    }

    /**
     * ITA s. 122.5(3.1)-(3.2): a $0 July quarter must not trigger lump-sum advancement and block later quarters from
     * advancing as a lump sum. Benefit year 2026 ($445 base, $234 child, $234 single supplement, 5% over $46,432):
     * Alex (income $63,000, $16,568 over $46,432 -> $828.40 reduction) has no child in July ($445 + $234 − $828.40 =
     * $0), so July is $0; a child born 2026-09-15 brings A to $913 ($913 − $828.40 = $84.60/yr = $21.15/quarter, under
     * $50), so October pays all three remaining quarters ($63.45) at once.
     */
    @Test
    void aZeroJulyQuarterDoesNotBlockLaterLumpSumAdvance() {
        var response = calculate(benefitYear(2026)
                .individual(person("1990-01-01", "63000")
                        .children(List.of(child("2026-09-15").build()))
                        .build())
                .build());

        assertGroceriesPaid(response).containsExactly(paid("2026-10", "63.45"));
        assertPaid(response, "63.45", "0");
    }

    // A child's death: ITA s. 122.5(2)(a); Taxation Act, 2007 s. 103.5, 103.14

    /**
     * Benefit year 2026 (the groceries benefit's $445, $445, $234, $234, 2% over $11,564, 5% over $46,432; Ontario's
     * $378 a person, 4% over $29,047 single or $36,309 for a family; energy $290, property tax $1,017, $73 + 10%). Alex,
     * single, income $30,000, rent $12,000; Sam, born 2022-03-10, Alex's eligible dependant, dies 2027-03-23. Federal:
     * July, October and January $1,124, $281 a quarter; April, Sam "died before the specified month" (s. 122.5(2)(a)):
     * $445 + $368.72 = $679, $169.75. The year $1,012.75. Ontario sales tax credit: July to March $756, April to June
     * $378 − 4% × $953 = $339.88. Energy and property tax credit "as if the deceased individual had not died" (s.
     * 103.14(1)(b), (2)): $290 + the least of $1,017, $2,400 and $313, $603 all year. The trillium benefit monthly: July
     * to March ($756 + $603) ÷ 12 = $113.25; April to June ($339.88 + $603) ÷ 12 = $78.5733, by the running total
     * $78.57, $78.58, $78.57; the year $1,254.97.
     */
    @Test
    void aChildsDeathAfterTheBaseYearEndsTheSalesTaxCreditsButNotTheEnergyCredit() {
        var response = calculate(benefitYear(2026)
                .individual(person("1990-01-01", "30000")
                        .children(List.of(
                                child("2022-03-10").died(day("2027-03-23")).build()))
                        .residence(rent("12000"))
                        .build())
                .build());

        assertGroceriesPaid(response)
                .containsExactly(
                        paid("2026-07", "281"),
                        paid("2026-10", "281"),
                        paid("2027-01", "281"),
                        paid("2027-04", "169.75"));
        assertProvincialPaid(response)
                .containsExactly(
                        provincial("2026-07", "113.25", "0"),
                        provincial("2026-08", "113.25", "0"),
                        provincial("2026-09", "113.25", "0"),
                        provincial("2026-10", "113.25", "0"),
                        provincial("2026-11", "113.25", "0"),
                        provincial("2026-12", "113.25", "0"),
                        provincial("2027-01", "113.25", "0"),
                        provincial("2027-02", "113.25", "0"),
                        provincial("2027-03", "113.25", "0"),
                        provincial("2027-04", "78.57", "0"),
                        provincial("2027-05", "78.58", "0"),
                        provincial("2027-06", "78.57", "0"));
        assertThat(month(response, "2027-04").provincialBenefit())
                .isInstanceOfSatisfying(
                        OntarioTrilliumBenefit.class,
                        benefit -> assertThat(benefit.findEnergyAndPropertyTaxCredit())
                                .hasValueSatisfying(
                                        credit -> assertThat(credit.annual()).isEqualTo(money("603"))));
        assertPaid(response, "1012.75", "1254.97");
    }

    /**
     * As the case above, but Sam dies 2025-09-15, in the base year. Federal: no qualified dependant (s. 122.5(2)(a)), $679
     * a year, $169.75 a quarter. Ontario sales tax credit: Alex alone, $339.88. Energy and property tax credit: s. 103.14
     * keeps only a death after the base year's end, so Sam is no qualified dependant (s. 103.5(2)(b)): Alex single, $603
     * − 2% × $953 = $583.94. The trillium benefit ($339.88 + $583.94) ÷ 12 = $76.985 a month, by the running total
     * $76.99 and $76.98 in turn, $923.82 a year. No child counted.
     */
    @Test
    void aChildsDeathInTheBaseYearEndsTheEnergyCreditsFamilyToo() {
        var response = calculate(benefitYear(2026)
                .individual(person("1990-01-01", "30000")
                        .children(List.of(
                                child("2022-03-10").died(day("2025-09-15")).build()))
                        .residence(rent("12000"))
                        .build())
                .build());

        assertGroceriesPaid(response)
                .containsExactly(
                        paid("2026-07", "169.75"),
                        paid("2026-10", "169.75"),
                        paid("2027-01", "169.75"),
                        paid("2027-04", "169.75"));
        assertProvincialPaid(response)
                .containsExactly(
                        provincial("2026-07", "76.99", "0"),
                        provincial("2026-08", "76.98", "0"),
                        provincial("2026-09", "76.99", "0"),
                        provincial("2026-10", "76.98", "0"),
                        provincial("2026-11", "76.99", "0"),
                        provincial("2026-12", "76.98", "0"),
                        provincial("2027-01", "76.99", "0"),
                        provincial("2027-02", "76.98", "0"),
                        provincial("2027-03", "76.99", "0"),
                        provincial("2027-04", "76.98", "0"),
                        provincial("2027-05", "76.99", "0"),
                        provincial("2027-06", "76.98", "0"));
        assertThat(response.months().stream().map(CreditMonth::children).toList())
                .containsOnly(0);
        assertThat(month(response, "2026-07").provincialSalesTaxCredit().annual())
                .isEqualTo(money("339.88"));
        assertThat(month(response, "2026-07").provincialBenefit())
                .isInstanceOfSatisfying(
                        OntarioTrilliumBenefit.class,
                        benefit -> assertThat(benefit.findEnergyAndPropertyTaxCredit())
                                .hasValueSatisfying(
                                        credit -> assertThat(credit.annual()).isEqualTo(money("583.94"))));
        assertPaid(response, "679", "923.82");
    }

    // The death or departure of a couple's federal recipient

    /**
     * Benefit year 2026. Alex (born 1970), no income, dies 2026-09-15; Sam (born 1955, $40,000), 64 or older at 2025's
     * end where Alex isn't, is Ontario's designated spouse (s. 103.7 applying ITA s. 122.5(5)). Their child, born 2016,
     * listed under Alex as a child of both, lives on with Sam. The response's months are Alex's, July to September (s.
     * 122.5(2)(a)). Federal July: $445 + $445 + $234 = $1,124, $281. Ontario, Sam's year (s. 103.2(2.1)): July to
     * September with Alex and the child, $1,134 − 4% × ($40,000 − $37,273, the seniors' income threshold, s.
     * 103.8(5)) = $1,024.92, $85.41 a month; October to June Sam and the child, $646.92, $53.91 a month; the year
     * $741.42, over $500, so monthly: $85.41 to Sam in each of the response's months, $256.23.
     */
    @Test
    void aChildOfBothStaysWithTheDesignatedSpouseAfterTheIndividualsDeath() {
        var response = calculate(benefitYear(2026)
                .individual(person("1970-03-01", "0")
                        .died(day("2026-09-15"))
                        .children(List.of(child("2016-03-01").childOfBoth(true).build()))
                        .build())
                .spouse(person("1955-03-01", "40000").build())
                .build());

        assertThat(response.months().stream().map(CreditMonth::month).toList())
                .containsExactly(YearMonth.parse("2026-07"), YearMonth.parse("2026-08"), YearMonth.parse("2026-09"));
        assertGroceriesPaid(response).containsExactly(paid("2026-07", "281"));
        assertThat(month(response, "2026-07").provincialSalesTaxCredit().paidTo())
                .isEqualTo(PaidTo.SPOUSE);
        assertThat(month(response, "2026-07").provincialSalesTaxCredit().annual())
                .isEqualTo(money("1024.92"));
        assertProvincialPaid(response)
                .containsExactly(
                        provincial("2026-07", "0", "85.41"),
                        provincial("2026-08", "0", "85.41"),
                        provincial("2026-09", "0", "85.41"));
        assertPaid(response, "281", "256.23");
    }

    /**
     * Benefit year 2026. Alex (56), no income, the federal recipient, dies 2026-07-07; Sam (71 at 2025's end), no
     * income, survives. The response is Alex's July alone (s. 122.5(2)(a)): $445 + $445 = $890, a quarter $222.50.
     * Ontario: Sam, the only senior, is the eligible individual (s. 103.7 applying s. 122.5(5)), Sam's year not ending
     * with Alex's death (s. 103.2(2.1)): July $756 ÷ 12 = $63, August to June $31.50 each, $346.50; $409.50, at most
     * $500, one payment to Sam in July.
     */
    @Test
    void theSeniorSpousesYearGoesOnAfterTheIndividualDies() {
        var response = calculate(benefitYear(2026)
                .individual(person("1970-03-01", "0").died(day("2026-07-07")).build())
                .spouse(person("1955-03-01", "0").build())
                .build());

        assertThat(response.months().stream().map(CreditMonth::month).toList())
                .containsExactly(YearMonth.parse("2026-07"));
        assertGroceriesPaid(response).containsExactly(paid("2026-07", "222.50"));
        assertProvincialPaid(response).containsExactly(provincial("2026-07", "0", "409.50"));
        assertPaid(response, "222.50", "409.50");
    }

    /**
     * Benefit year 2026. Alex (56), $20,000, the federal recipient, leaves Canada on 2026-10-15; Sam (71), $10,000,
     * stays. Federal: $890 a year on each month's household, Sam Alex's qualified relation throughout; July and
     * October, Alex resident at their beginning: $222.50 each; January and April, a non-resident (s. 122.5(2)(c)):
     * nothing. Ontario: Sam the eligible individual; Alex, described in s. 122.5(2) from November, is no qualified
     * relation then (s. 103.6(1)). July to October $756 (under the seniors' $37,273, s. 103.8(5)), $63 a month;
     * November to June $378, $31.50. The year $504, over $500, so monthly, to Sam.
     */
    @Test
    void theSeniorSpouseIsSingleOnceTheIndividualIsAbroad() {
        var response = calculate(benefitYear(2026)
                .individual(person("1970-03-01", "20000")
                        .leftCanada(day("2026-10-15"))
                        .build())
                .spouse(person("1955-03-01", "10000").build())
                .build());

        assertGroceriesPaid(response).containsExactly(paid("2026-07", "222.50"), paid("2026-10", "222.50"));
        assertThat(response.months().stream()
                        .map(m -> m.groceriesAndEssentials().annual())
                        .toList())
                .containsOnly(money("890"));
        assertProvincialPaid(response)
                .containsExactly(
                        provincial("2026-07", "0", "63"),
                        provincial("2026-08", "0", "63"),
                        provincial("2026-09", "0", "63"),
                        provincial("2026-10", "0", "63"),
                        provincial("2026-11", "0", "31.50"),
                        provincial("2026-12", "0", "31.50"),
                        provincial("2027-01", "0", "31.50"),
                        provincial("2027-02", "0", "31.50"),
                        provincial("2027-03", "0", "31.50"),
                        provincial("2027-04", "0", "31.50"),
                        provincial("2027-05", "0", "31.50"),
                        provincial("2027-06", "0", "31.50"));
        assertPaid(response, "445", "504");
    }

    // Residence, a birth and shared custody

    /**
     * Benefit year 2026. Alex, 36, single, $20,000, leaves Canada on 2026-09-15. s. 122.5(3.005): $445 + the lesser of
     * $234 and 2% × $8,436 = $168.72, $613.72 a year, $153.43 a quarter: July's on July 3 (the 5th a Sunday); October,
     * January and April, a non-resident at their beginning (s. 122.5(2)(c)): nothing. Ontario: $378, $31.50 a month for
     * July to September, resident in Ontario at their beginning (s. 103.8(2) para. 1): $94.50, at most $500, one
     * payment on July 10.
     */
    @Test
    void aDepartureEndsBothCreditsFromTheNextMonthsBeginning() {
        var response = calculate(benefitYear(2026)
                .individual(person("1990-02-10", "20000")
                        .leftCanada(day("2026-09-15"))
                        .build())
                .build());

        assertGroceriesPaid(response).containsExactly(paid("2026-07", "153.43"));
        assertThat(month(response, "2026-07").groceriesAndEssentials().findPaymentDate())
                .contains(day("2026-07-03"));
        assertProvincialPaid(response).containsExactly(provincial("2026-07", "94.50", "0"));
        assertThat(month(response, "2026-07").provincialBenefit().findPaymentDate())
                .contains(day("2026-07-10"));
        assertPaid(response, "153.43", "94.50");
    }

    /**
     * Benefit year 2026. Alex, single, $57,000; a child is born 2026-11-10. July: $445 + $234 − 5% × $10,568 = $150.60 a
     * year, $37.65 a quarter, under $50, the later quarters expected the same (no child foreseen): the year paid in July
     * ((3.1), (3.2)). October: no child at its beginning, $37.65, already paid. January and April: a qualified
     * dependant, not an eligible dependant for 2025: $445 + $234 + $234 − $528.40 = $384.60, $96.15 a quarter, less
     * the $37.65 paid in July for each: $58.50. Ontario nil.
     */
    @Test
    void aBirthAfterTheYearPaidAtOncePaysTheExcess() {
        var response = calculate(benefitYear(2026)
                .individual(person("1980-01-15", "57000")
                        .marriedOrParentSince(day("2026-11-10"))
                        .children(List.of(child("2026-11-10").build()))
                        .build())
                .build());

        assertGroceriesPaid(response)
                .containsExactly(paid("2026-07", "150.60"), paid("2027-01", "58.50"), paid("2027-04", "58.50"));
        assertPaid(response, "267.60", "0");
    }

    /**
     * Benefit year 2026. Alex, single, no 2025 income, has a child born 2026-03-10. (3.005)(c)'s $445 needs the child
     * to be Alex's eligible dependant for 2025, which no one born in 2026 was: $445 + (d) $234 + (e) $234 = $913, $228.25
     * a quarter. Ontario (s. 103.8(3) (c), (d)): $378 for the child either way, $756, $63 a month.
     */
    @Test
    void aChildBornAfterTheBaseYearIsNoEligibleDependantForIt() {
        var response = calculate(benefitYear(2026)
                .individual(person("1992-05-05", "0")
                        .marriedOrParentSince(day("2026-03-10"))
                        .children(List.of(child("2026-03-10").build()))
                        .build())
                .build());

        assertGroceriesPaid(response)
                .containsExactly(
                        paid("2026-07", "228.25"),
                        paid("2026-10", "228.25"),
                        paid("2027-01", "228.25"),
                        paid("2027-04", "228.25"));
        assertThat(response.months().stream()
                        .map(m -> m.provincialBenefit().paid())
                        .toList())
                .containsOnly(money("63"));
        assertPaid(response, "913", "756");
    }

    /**
     * Benefit year 2026. Alex, single, $16,714, shares custody of a child born 2015-06-01, an eligible dependant for
     * 2025. s. 122.5(3.06): ½ × (A $445 + $445 + $234 = $1,124, B without the child $445 + 2% × $5,150 = $548) = $836,
     * $209 a quarter. Ontario, s. 103.8(4): ½ × ($756 + $378) = $567, over $500, monthly $47.25.
     */
    @Test
    void aSharedCustodyParentIsPaidHalfOfWithAndWithoutTheChild() {
        var response = calculate(benefitYear(2026)
                .individual(person("1985-04-01", "16714")
                        .marriedOrParentSince(day("2015-06-01"))
                        .children(List.of(child("2015-06-01")
                                .sharedCustody(List.of(monthsFrom("2026-07")))
                                .build()))
                        .build())
                .build());

        assertGroceriesPaid(response)
                .containsExactly(
                        paid("2026-07", "209"), paid("2026-10", "209"), paid("2027-01", "209"), paid("2027-04", "209"));
        assertThat(response.months().stream()
                        .map(m -> m.provincialBenefit().paid())
                        .toList())
                .containsOnly(money("47.25"));
        assertPaid(response, "836", "567");
    }

    /**
     * As the case above, but Alex is a shared-custody parent at the beginning of July to September 2026 and January to
     * June 2027 only; October to December the child is the other parent's alone, none of Alex's qualified dependants
     * (s. 122.5(6)(b)). Federal on each specified month's household (s. 122.5(3.005), (3.06)): July, January, April
     * $836, $209; October single, $548, $137; the year $764. Ontario each month's (s. 103.8(3), (4)): $567, $47.25 a
     * month, but $378, $31.50 October to December; the year 9 × $47.25 + 3 × $31.50 = $519.75, monthly. Children 1, 0
     * October to December.
     */
    @Test
    void sharedCustodyThatStopsAndStartsIsEachMonthsOwn() {
        var response = calculate(benefitYear(2026)
                .individual(person("1985-04-01", "16714")
                        .marriedOrParentSince(day("2015-06-01"))
                        .children(List.of(child("2015-06-01")
                                .eligible(List.of(months("2026-07", "2026-09"), monthsFrom("2027-01")))
                                .sharedCustody(List.of(months("2026-07", "2026-09"), monthsFrom("2027-01")))
                                .build()))
                        .build())
                .build());

        assertYearsAmounts(response)
                .containsExactly(
                        amounts("2026-07", 1, "836", "567"),
                        amounts("2026-08", 1, "836", "567"),
                        amounts("2026-09", 1, "836", "567"),
                        amounts("2026-10", 0, "548", "378"),
                        amounts("2026-11", 0, "548", "378"),
                        amounts("2026-12", 0, "548", "378"),
                        amounts("2027-01", 1, "836", "567"),
                        amounts("2027-02", 1, "836", "567"),
                        amounts("2027-03", 1, "836", "567"),
                        amounts("2027-04", 1, "836", "567"),
                        amounts("2027-05", 1, "836", "567"),
                        amounts("2027-06", 1, "836", "567"));
        assertGroceriesPaid(response)
                .containsExactly(
                        paid("2026-07", "209"), paid("2026-10", "137"), paid("2027-01", "209"), paid("2027-04", "209"));
        assertProvincialPaid(response)
                .containsExactly(
                        provincial("2026-07", "47.25", "0"),
                        provincial("2026-08", "47.25", "0"),
                        provincial("2026-09", "47.25", "0"),
                        provincial("2026-10", "31.50", "0"),
                        provincial("2026-11", "31.50", "0"),
                        provincial("2026-12", "31.50", "0"),
                        provincial("2027-01", "47.25", "0"),
                        provincial("2027-02", "47.25", "0"),
                        provincial("2027-03", "47.25", "0"),
                        provincial("2027-04", "47.25", "0"),
                        provincial("2027-05", "47.25", "0"),
                        provincial("2027-06", "47.25", "0"));
        assertPaid(response, "764", "519.75");
    }

    // The trillium benefit's payments: Taxation Act, 2007 s. 103.3(3.0.1)

    /**
     * Benefit year 2026. Alex and Sam, 41 and 39, no 2025 income; Alex asked in the 2025 return for the trillium benefit
     * as a single payment. Federal: $890 a year, $222.50 a quarter. Ontario: Alex the eligible individual, $756, over
     * $500; the request made (s. 103.3(3.1)) and nothing revoking it ((3.3)): "a single payment during or after the
     * last month" ((3.0.1) para. 2), $756 in June 2027.
     */
    @Test
    void aSinglePaymentAskedForIsPaidInJune() {
        var response = calculate(benefitYear(2026)
                .individual(person("1985-04-12", "0").singlePayment(true).build())
                .spouse(person("1986-08-30", "0").build())
                .build());

        assertGroceriesPaid(response)
                .containsExactly(
                        paid("2026-07", "222.50"),
                        paid("2026-10", "222.50"),
                        paid("2027-01", "222.50"),
                        paid("2027-04", "222.50"));
        assertProvincialPaid(response).containsExactly(provincial("2027-06", "756", "0"));
        assertPaid(response, "890", "756");
    }

    /**
     * Benefit year 2026. Alex and Sam, 41 and 39, no 2025 income, renting in Northern Ontario through 2025, Alex $9,000
     * of the rent, Sam $3,000; Alex moves out of Northern Ontario on 2026-12-15. Federal $890, $222.50 a quarter.
     * Ontario sales tax credit $756, $63 a month. Energy and property tax credit (s. 103.9(3)): occupancy cost 20% ×
     * $12,000 = $2,400; F $290; G the least of $1,017, $2,400 and $73 + $240 = $313: $603, $50.25 a month, Alex's.
     * Northern Ontario energy credit (s. 103.12(3) para. 2): $290 ÷ 12 a month for July to December, resident in
     * Northern Ontario at their beginning (s. 103.12(2) para. 1), $145. The year $1,504, monthly, to Alex: July to
     * December $137.41666… each, by the running total $137.42, $137.41, $137.42, $137.42, $137.41, $137.42; January to
     * June $113.25.
     */
    @Test
    void theTrilliumBenefitsThreeCreditsLeavingTheNorthInDecember() {
        var response = calculate(benefitYear(2026)
                .individual(person("1985-04-12", "0")
                        .residence(Residence.builder()
                                .rent(money("9000"))
                                .provincial(OntarioResidence.builder()
                                        .northern(true)
                                        .leftNorth(day("2026-12-15"))
                                        .build())
                                .build())
                        .build())
                .spouse(person("1986-08-30", "0").residence(rent("3000")).build())
                .build());

        assertGroceriesPaid(response)
                .containsExactly(
                        paid("2026-07", "222.50"),
                        paid("2026-10", "222.50"),
                        paid("2027-01", "222.50"),
                        paid("2027-04", "222.50"));
        assertProvincialPaid(response)
                .containsExactly(
                        provincial("2026-07", "137.42", "0"),
                        provincial("2026-08", "137.41", "0"),
                        provincial("2026-09", "137.42", "0"),
                        provincial("2026-10", "137.42", "0"),
                        provincial("2026-11", "137.41", "0"),
                        provincial("2026-12", "137.42", "0"),
                        provincial("2027-01", "113.25", "0"),
                        provincial("2027-02", "113.25", "0"),
                        provincial("2027-03", "113.25", "0"),
                        provincial("2027-04", "113.25", "0"),
                        provincial("2027-05", "113.25", "0"),
                        provincial("2027-06", "113.25", "0"));
        assertThat(month(response, "2026-12").provincialBenefit())
                .isInstanceOfSatisfying(OntarioTrilliumBenefit.class, benefit -> {
                    assertThat(benefit.findEnergyAndPropertyTaxCredit())
                            .hasValueSatisfying(
                                    credit -> assertThat(credit.annual()).isEqualTo(money("603")));
                    assertThat(benefit.findNorthernEnergyCredit())
                            .hasValueSatisfying(
                                    credit -> assertThat(credit.annual()).isEqualTo(money("290")));
                });
        assertThat(month(response, "2027-01").provincialBenefit())
                .isInstanceOfSatisfying(
                        OntarioTrilliumBenefit.class,
                        benefit ->
                                assertThat(benefit.findNorthernEnergyCredit()).isEmpty());
        assertPaid(response, "890", "1504");
    }

    // A projected benefit year

    /**
     * Benefit year 2031 (the 2030 taxation year), prices rising 2.5% a year, July alone. Alex and Sam, a couple in
     * their fifties, $60,000 of 2030 income, all Alex's. Each year's amount is the year before's unrounded × (1 + the
     * ratio), rounded only for use (ITA s. 117.1(1)(a), (3); Taxation Act, 2007 s. 23(3.3) G, (4)): from July 2027, the
     * last year stored, 1.025^4 = 1.103812890625. The working was first made on July 2026's amounts, before 2027's
     * were stored, and worked again on 2027's after the engine ran (2026-12-17).
     *
     * <p>Federal: (3.005) ends with April 2031 (s. 122.5(4.5)), so July 2031 is s. 122.5(3)'s, July 2027's unrounded
     * $365.6735 and $47,638.8508: × 1.1038129, $403.64, $404, and $52,584.38, $52,584 (from the rounded $366 it would
     * be $404.00 too; from the rounded $47,639 $52,584.54, $52,585). A = $404 + $404 for Sam = $808; B = 5% × ($60,000 −
     * $52,584) = $370.80; $437.20 a year, $109.30 a quarter, not under $50: paid in July.
     *
     * <p>Ontario (s. 103.8(3)), Alex the eligible individual, neither a senior: July 2027's unrounded $385.5435 and
     * $37,071.4951: $425.57, $426 (from the rounded $386 it would be $426.07, $426 too), and $40,919.99, $40,920. $426
     * × 2 = $852, less 4% × ($60,000 − $40,920) = $763.20: $88.80 for the year, over $2 and at most $500, one payment
     * (s. 103.3(3.0.1) para. 3), in July.
     */
    @Test
    void aProjectedYearIsIndexedFromTheUnroundedAmounts() {
        var response = calculate(benefitYear(2031)
                .inflationRate(Rate.of("0.025"))
                .individual(person("1975-04-10", "60000").build())
                .spouse(person("1976-09-20", "0").build())
                .firstMonth(YearMonth.parse("2031-07"))
                .lastMonth(YearMonth.parse("2031-07"))
                .build());

        assertYearsAmounts(response).containsExactly(amounts("2031-07", 0, "437.20", "88.80"));
        assertGroceriesPaid(response).containsExactly(paid("2031-07", "109.30"));
        assertProvincialPaid(response).containsExactly(provincial("2031-07", "88.80", "0"));
        assertPaid(response, "109.30", "88.80");
    }

    /**
     * Ontario TA 2007 s. 103.13(2): when a couple has only one spouse eligible for NOEC (e.g., spouse lives in Northern
     * Ontario while individual does not), NOEC is resolved first and directs OEPTC to the NOEC recipient (spouse).
     */
    @Test
    void northernEnergyCreditPayeeReceivesOeptcUnderSection10313Sub2() {
        var response = calculate(benefitYear(2026)
                .individual(
                        person("1985-05-01", "20000").residence(rent("12000")).build())
                .spouse(person("1986-05-01", "10000")
                        .residence(Residence.builder()
                                .rent(money("12000"))
                                .provincial(OntarioResidence.builder()
                                        .northern(true)
                                        .build())
                                .build())
                        .build())
                .firstMonth(YearMonth.parse("2026-07"))
                .lastMonth(YearMonth.parse("2026-07"))
                .build());

        assertThat(month(response, "2026-07").provincialBenefit())
                .isInstanceOfSatisfying(OntarioTrilliumBenefit.class, benefit -> {
                    assertThat(benefit.findNorthernEnergyCredit()).isPresent();
                    assertThat(benefit.findNorthernEnergyCredit().get().paidTo())
                            .isEqualTo(PaidTo.SPOUSE);
                    assertThat(benefit.findEnergyAndPropertyTaxCredit()).isPresent();
                    assertThat(benefit.findEnergyAndPropertyTaxCredit().get().paidTo())
                            .isEqualTo(PaidTo.SPOUSE);
                });
    }

    /**
     * Ontario TA 2007 s. 103.13(2) applies only when the month's OTB actually includes a positive NOEC: when household
     * income phases NOEC down to $0.00, OEPTC is not redirected to the Northern spouse.
     */
    @Test
    void phasedOutZeroNoecDoesNotRedirectOeptc() {
        var response = calculate(benefitYear(2026)
                .individual(
                        person("1985-05-01", "80000").residence(rent("18000")).build())
                .spouse(person("1986-05-01", "30000")
                        .residence(Residence.builder()
                                .rent(money("18000"))
                                .provincial(OntarioResidence.builder()
                                        .northern(true)
                                        .build())
                                .build())
                        .build())
                .firstMonth(YearMonth.parse("2026-07"))
                .lastMonth(YearMonth.parse("2026-07"))
                .build());

        assertThat(month(response, "2026-07").provincialBenefit())
                .isInstanceOfSatisfying(OntarioTrilliumBenefit.class, benefit -> {
                    assertThat(benefit.findNorthernEnergyCredit()).isPresent();
                    assertThat(benefit.findNorthernEnergyCredit().get().annual())
                            .isEqualTo(Money.ZERO);
                    assertThat(benefit.findEnergyAndPropertyTaxCredit()).isPresent();
                    assertThat(benefit.findEnergyAndPropertyTaxCredit().get().paidTo())
                            .isEqualTo(PaidTo.INDIVIDUAL);
                });
    }

    /**
     * Ontario TA 2007 s. 103.13(2) + s. 103.11(2): when only one spouse is a senior and the non-senior spouse receives
     * a positive NOEC, s. 103.13(2) bars the senior from OEPTC while s. 103.11(2) bars the non-senior, so neither
     * receives OEPTC.
     */
    @Test
    void nonSeniorNoecPayeeSuppressesOeptcWhenOnlyOtherSpouseIsSenior() {
        var response = calculate(benefitYear(2026)
                .individual(
                        person("1958-05-01", "20000").residence(rent("12000")).build())
                .spouse(person("1986-05-01", "10000")
                        .residence(Residence.builder()
                                .rent(money("12000"))
                                .provincial(OntarioResidence.builder()
                                        .northern(true)
                                        .build())
                                .build())
                        .build())
                .firstMonth(YearMonth.parse("2026-07"))
                .lastMonth(YearMonth.parse("2026-07"))
                .build());

        assertThat(month(response, "2026-07").provincialBenefit())
                .isInstanceOfSatisfying(OntarioTrilliumBenefit.class, benefit -> {
                    assertThat(benefit.findNorthernEnergyCredit()).isPresent();
                    assertThat(benefit.findNorthernEnergyCredit().get().paidTo())
                            .isEqualTo(PaidTo.SPOUSE);
                    assertThat(benefit.findNorthernEnergyCredit().get().annual().isPositive())
                            .isTrue();
                    assertThat(benefit.findEnergyAndPropertyTaxCredit()).isEmpty();
                });
    }
}
