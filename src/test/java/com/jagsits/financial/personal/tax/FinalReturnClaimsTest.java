package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * What a final return and a separate return of rights or things claim of the provisions capped together across returns
 * (ITA s. 118.93 and the province's counterpart): per-line entitlements on each return, static refusals for zero
 * entitlement, and the combined credit-total cap against one return.
 */
class FinalReturnClaimsTest implements WithAssertions {

    private static final PersonId SAM = PersonId.of("sam");

    private final PersonalTaxCalculator calculator = PersonalTaxEngineTestUtils.calculator();
    private final PersonalTaxNormalizer normalizer = PersonalTaxEngineTestUtils.normalizer();

    /**
     * Sam, 60, disabled, with interest of $30,000 and $4,000 of medical expenses, dies June 30, 2026, owed $20,000 of
     * salary, the separate return elected.
     */
    private PersonalTax sam(
            PersonalTaxRequest.@Nullable SeparateReturnClaims finalClaims,
            PersonalTaxRequest.@Nullable SeparateReturnClaims separateClaims,
            boolean elected) {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(60)
                        .disability(true)
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(SAM)
                                .amount(Money.of("4000"))
                                .build()))
                        .interestAndInvestmentIncome(Money.of("30000"))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("20000"))
                        .rightsOrThingsReturn(
                                elected
                                        ? PersonalTaxRequest.RightsOrThingsReturn.builder()
                                                .claims(separateClaims)
                                                .build()
                                        : null)
                        .finalReturnClaims(finalClaims)
                        .build()))
                .build();
        return Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(SAM))
                .tax();
    }

    /** The final return's claims of s. 118.93's listed lines, as it filed them. */
    private static PersonalTaxRequest.SeparateReturnClaims claimed(PersonalTax tax) {
        return ListedLine.asFiled(tax.federalCredits(), tax.provincial());
    }

    /**
     * Every claim the calculator chose, of both returns, read from the response's lines (the final return's
     * federalCredits and provincial, the separate return's rightsOrThingsCredits and rightsOrThingsProvincial) and
     * given back: both returns file the same.
     */
    @Test
    void claimsGivenAsChosenFileTheSame() {
        var chosen = sam(null, null, true);
        var given = sam(
                claimed(chosen),
                ListedLine.asFiled(
                        chosen.findRightsOrThingsCredits().orElseThrow(),
                        Objects.requireNonNull(chosen.rightsOrThingsProvincial())),
                true);

        assertThat(given).isEqualTo(chosen);
    }

    /**
     * Every split the calculator may choose, given back as the claims of both returns, is one its own validation takes
     * (s. 118.93, Taxation Act, 2007 s. 8 para. 11): across medical expenses below, near and past either return's 3%,
     * the final return's own line 33200 (on 3% of its own income) passing one return's (on 3% of both).
     */
    @Test
    void everySplitChosenIsOneTheValidationTakes() {
        for (String medical : List.of("0", "400", "1500", "3254.94", "9000")) {
            for (String owed : List.of("5000", "28357.71")) {
                var request = PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                                .id(SAM)
                                .province(Province.ON)
                                .age(54)
                                .pensionPlanIncome(Money.of("24377"))
                                .oasPension(Money.of("8023.23"))
                                .interestAndInvestmentIncome(Money.of("35320.21"))
                                .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                        .payerId(SAM)
                                        .amount(Money.of(medical))
                                        .build()))
                                .dateOfDeath(LocalDate.parse("2026-02-06"))
                                .employmentIncomeOwedAtDeath(Money.of(owed))
                                .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                        .elected(true)
                                        .build())
                                .build()))
                        .build();
                var optimized = calculator.optimized(normalizer.normalize(request));

                assertThat(ElectingPersonalTaxCalculatorTest.asFiled(calculator.calculate(optimized.request())))
                        .as("medical %s, owed %s", medical, owed)
                        .isEqualTo(ElectingPersonalTaxCalculatorTest.asFiled(optimized.result()));
            }
        }
    }

    /**
     * The request's own default is among the ways the calculator weighs (docs/model/personal-tax.md, Final returns and
     * rights-or-things returns): with both returns' claims left out, the split chosen leaves the household no more tax
     * less the payments the returns deem than the final return's claims given with every line left out. Across a
     * tuition carry-forward the final return claims (counted in one return's total, so the all-at-own way is held to
     * the total less it) and medical expenses past either return's 3%.
     */
    @Test
    void theSplitChosenLeavesNoMoreThanTheDefault() {
        for (String tuition : List.of("0", "6000")) {
            for (String medical : List.of("4000", "12000")) {
                var person = PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(55)
                        .interestAndInvestmentIncome(Money.of("30000"))
                        .tuitionCarriedForward(Money.of(tuition))
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(SAM)
                                .amount(Money.of(medical))
                                .build()))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("60000"))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .build())
                        .build();
                var chosen = household(calculator
                        .optimized(normalizer.normalize(PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(person))
                                .build()))
                        .result());
                var asDefault = household(calculator
                        .optimized(normalizer.normalize(PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(person.toBuilder()
                                        .finalReturnClaims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                                .build())
                                        .build()))
                                .build()))
                        .result());

                assertThat(chosen.isGreaterThan(asDefault))
                        .as("tuition %s, medical %s: %s against %s", tuition, medical, chosen, asDefault)
                        .isFalse();
            }
        }
    }

    private static Money household(PersonalTaxResponse response) {
        var tax = Objects.requireNonNull(response.people().get(SAM)).tax();
        return tax.everyReturnsTax().minus(tax.paymentsDeemed().total());
    }

    /**
     * The convention's fill (docs/model/personal-tax.md, Conventions: the separate return's claims left out beside claims
     * given), worked by hand before the engine ran. Sam, 71, exempt from EI, $40,000 of salary none of it pensionable (no CPP), $3,000 of
     * medical expenses, a $2,000 federal tuition carry-forward, dies June 30, 2026, owed $10,000 of salary, the separate
     * return elected; the final return gives its line 33200 nil (and Ontario's), the separate return its line 33200
     * $500 (and Ontario's), the rest left out. One return (the $10,000 in its income, every line in full): line 33200
     * $3,000 − 3% × $50,000 = $1,500, line 31260 $1,501 (the lesser of $1,501 and $50,000), line 32300 $2,000 (its tax
     * takes it all): $5,001. The final return: line 33200 nil as given, line 31260 $1,501 (on its own $40,000), line
     * 32300 $2,000: $3,501. Left for the separate return: $5,001 − $3,501 − $500 = $1,000, filled in order: lines 31600
     * and 31800 nil (no entitlement), line 31260 the lesser of the deceased's own $1,501 (on the final return's $40,000,
     * whatever it claims), one return's $1,501 and the $1,000 left: $1,000; the rest nil; its tuition nil. Ontario:
     * one return's line 58769 $1,500 (3% of $50,000 under $2,940), its tuition nil; the final return nil; the separate
     * return $500 as given. The two returns' federal lines together, $5,001, are one return's.
     */
    @Test
    void conventionFillsTheRestOfOneReturnsTotalTuitionCountedOnBoth() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(71)
                        .eiExempt(true)
                        .employmentIncome(Money.of("40000"))
                        .pensionableEarnings(Money.ZERO)
                        .pensionableMonths(0)
                        .tuitionCarriedForward(Money.of("2000"))
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(SAM)
                                .amount(Money.of("3000"))
                                .build()))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("10000"))
                        .finalReturnClaims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                .allowableMedicalExpenses(Money.ZERO)
                                .provincialAllowableMedicalExpenses(Money.ZERO)
                                .build())
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .allowableMedicalExpenses(Money.of("500"))
                                        .provincialAllowableMedicalExpenses(Money.of("500"))
                                        .build())
                                .build())
                        .build()))
                .build();
        var tax = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(SAM))
                .tax();
        var finalReturn = tax.federalCredits();
        var separate = tax.findRightsOrThingsCredits().orElseThrow();

        assertThat(finalReturn.medicalExpenses()).isEqualTo(Money.ZERO);
        assertThat(finalReturn.canadaEmployment()).isEqualTo(Money.of("1501"));
        assertThat(finalReturn.tuition()).isEqualTo(Money.of("2000"));
        assertThat(separate.medicalExpenses()).isEqualTo(Money.of("500"));
        assertThat(separate.canadaEmployment()).isEqualTo(Money.of("1000"));
        assertThat(separate.tuition()).isEqualTo(Money.ZERO);
        assertThat(separate.sum(CreditAmounts.SEPARATE_RETURN_LISTED)).isEqualTo(Money.of("1500"));
        assertThat(finalReturn
                        .sum(CreditAmounts.SEPARATE_RETURN_LISTED)
                        .plus(separate.sum(CreditAmounts.SEPARATE_RETURN_LISTED)))
                .isEqualTo(Money.of("5001"));
        assertThat(Objects.requireNonNull(tax.rightsOrThingsProvincial()).medicalExpenseAmount())
                .isEqualTo(Money.of("500"));
    }

    /**
     * Alex (2025: $7,000 of employment income, $600 of base CPP and $200 of EI from pay, $3,000 of medical expenses)
     * dies owed $5,000 of salary, elected onto a separate return that claims no medical expenses, the final return's
     * claims left out: the request's own convention claims the final return's listed lines in full up to one return's
     * total, never all of them past it. Worked by hand before the engine ran (ITA s. 118.93, s. 118.2(1), s. 118(10)):
     * one return's listed total, on $12,000, line 33200 $3,000 − $360 = $2,640, the Canada employment amount $1,471,
     * the CPP and EI amounts $800: $4,911 (Ontario $2,640 + $800 = $3,440). The final return in order: line 33200 the
     * deceased's own $3,000 − 3% × $7,000 = $2,790, the Canada employment amount $1,471, the CPP and EI amounts the
     * $650 left ($4,911 − $2,790 − $1,471); Ontario line 33200 $2,790 and CPP and EI $650. The separate return the rest:
     * nil. Filed, not refused on {@code rightsOrThingsReturn.claims}.
     */
    @Test
    void separateReturnClaimsGivenAloneLeaveTheFinalReturnWithinOneReturnsTotal() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2025))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(40)
                        .employmentIncome(Money.of("7000"))
                        .payDeductions(PersonalTaxRequest.PayDeductions.builder()
                                .baseCppContributions(Money.of("600"))
                                .enhancedCppContributions(Money.ZERO)
                                .eiPremiums(Money.of("200"))
                                .build())
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(SAM)
                                .amount(Money.of("3000"))
                                .build()))
                        .dateOfDeath(LocalDate.parse("2025-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("5000"))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .allowableMedicalExpenses(Money.ZERO)
                                        .provincialAllowableMedicalExpenses(Money.ZERO)
                                        .build())
                                .build())
                        .build()))
                .build();
        var tax = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(SAM))
                .tax();
        var finalReturn = tax.federalCredits();
        var separate = tax.findRightsOrThingsCredits().orElseThrow();

        assertThat(finalReturn.medicalExpenses()).isEqualTo(Money.of("2790"));
        assertThat(finalReturn.canadaEmployment()).isEqualTo(Money.of("1471"));
        assertThat(finalReturn.cppContributions().plus(finalReturn.eiPremiums()))
                .isEqualTo(Money.of("650"));
        assertThat(tax.provincial().medicalExpenseAmount()).isEqualTo(Money.of("2790"));
        assertThat(tax.provincial().cppEiAmounts()).isEqualTo(Money.of("650"));
        assertThat(separate.sum(CreditAmounts.SEPARATE_RETURN_LISTED)).isEqualTo(Money.ZERO);
        assertThat(Objects.requireNonNull(tax.rightsOrThingsProvincial()).cppEiAmounts())
                .isEqualTo(Money.ZERO);
    }

    /**
     * s. 118.93's one total: the claims given on either return stand, and the final return's lines left out take only
     * what the total leaves after them (docs/model/personal-tax.md, Conventions, s. 118.93's one total), worked by hand
     * before the engine ran ({@code separate-return-given-line-before-the-final-returns-left-out}). Sam as above, the
     * separate return's line 33200 given $500, federal and Ontario. One return's listed total $4,911 (Ontario $3,440);
     * less the $500 given, $4,411 (Ontario $2,940) for the final return's lines left out, in order: line 33200 its own
     * $2,790, the Canada employment amount $1,471, the CPP and EI amounts the $150 left ($4,411 − $2,790 − $1,471);
     * Ontario line 33200 $2,790 and CPP and EI $150. The separate return's line 33200 $500 as given, its other lines the
     * rest of the total, nil. Before, the final return took its $4,911 beside the $500 and the lawful claim was refused
     * on {@code rightsOrThingsReturn.claims}.
     */
    @Test
    void separateReturnsGivenLineComesBeforeTheFinalReturnsLinesLeftOut() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2025))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(40)
                        .employmentIncome(Money.of("7000"))
                        .payDeductions(PersonalTaxRequest.PayDeductions.builder()
                                .baseCppContributions(Money.of("600"))
                                .enhancedCppContributions(Money.ZERO)
                                .eiPremiums(Money.of("200"))
                                .build())
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(SAM)
                                .amount(Money.of("3000"))
                                .build()))
                        .dateOfDeath(LocalDate.parse("2025-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("5000"))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .allowableMedicalExpenses(Money.of("500"))
                                        .provincialAllowableMedicalExpenses(Money.of("500"))
                                        .build())
                                .build())
                        .build()))
                .build();
        var tax = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(SAM))
                .tax();
        var finalReturn = tax.federalCredits();
        var separate = tax.findRightsOrThingsCredits().orElseThrow();

        assertThat(finalReturn.medicalExpenses()).isEqualTo(Money.of("2790"));
        assertThat(finalReturn.canadaEmployment()).isEqualTo(Money.of("1471"));
        assertThat(finalReturn.cppContributions().plus(finalReturn.eiPremiums()))
                .isEqualTo(Money.of("150"));
        assertThat(tax.provincial().medicalExpenseAmount()).isEqualTo(Money.of("2790"));
        assertThat(tax.provincial().cppEiAmounts()).isEqualTo(Money.of("150"));
        assertThat(separate.medicalExpenses()).isEqualTo(Money.of("500"));
        assertThat(separate.sum(CreditAmounts.SEPARATE_RETURN_LISTED)).isEqualTo(Money.of("500"));
        assertThat(Objects.requireNonNull(tax.rightsOrThingsProvincial()).medicalExpenseAmount())
                .isEqualTo(Money.of("500"));
    }

    /**
     * Alex, 60, with $20,000 of interest, $6,000 of medical expenses and $2,000 of gifts ({@code ownGifts} where
     * {@code ownGiftsGiven}, else the household's), dies June 30, 2026, owed $100,000 of salary, the separate return
     * elected with its gifts claim given, $500.
     */
    private PersonalTax alexWithGifts(boolean ownGiftsGiven) {
        var person = PersonalTaxRequest.Taxpayer.builder()
                .id(SAM)
                .province(Province.ON)
                .age(60)
                .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                        .payerId(SAM)
                        .amount(Money.of("6000"))
                        .build()))
                .interestAndInvestmentIncome(Money.of("20000"))
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentIncomeOwedAtDeath(Money.of("100000"))
                .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                        .elected(true)
                        .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                .giftsClaimed(Money.of("500"))
                                .build())
                        .build());
        var request = PersonalTaxRequest.builder().year(Year.of(2026));
        if (ownGiftsGiven) {
            person.ownGifts(Money.of("2000")).giftsClaimed(Money.ZERO);
        } else {
            request.donations(Money.of("2000"));
        }
        return Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(
                                request.people(List.of(person.build())).build()))
                        .people()
                        .get(SAM))
                .tax();
    }

    /**
     * s. 118.93's one total counts the gifts' credit (s. 118.1 is among "sections 118.01 to 118.7"), so the gifts' credit
     * room the two returns leave goes to the other listed lines, at the lowest rate; worked by hand before the engine
     * ran ({@code separate-return-gifts-room-for-the-listed-lines}). One return ($120,000): line 33200 $6,000 − $2,890 =
     * $3,110 and line 31260 $1,501, $4,611; the gifts' credit on all $2,000, 14% × $200 + 29% × $1,800 = $550; Ontario's
     * line 33200 $3,060 and gifts 5.05% × $200 + 11.16% × $1,800 = $210.98. The separate return's $500: $115 federal,
     * $43.58 Ontario. The final return's gifts left out, its tax nil, it claims none: the room is $435 of credit, at 14%
     * $3,107.14, and Ontario's $167.40, at 5.05% $3,314.85. The final return claims $4,611 of its own $5,400 (one return's
     * total, Ontario's $3,060), the separate return the room on line 33200. Both returns' gifts claims given (the final
     * return's nil), the final return's fill takes the room too: $5,400 of $4,611 + $3,107.14 (Ontario's $5,400 of
     * $3,060 + $3,314.85), the separate return the $2,318.14 left (Ontario's $974.85). Each within the total: federal
     * $7,718.14 × 14% + $115 = $1,195.5396, one return's $1,195.54.
     */
    @Test
    void theGiftsCreditRoomLeftGoesToTheOtherListedLines() {
        var finalLeftOut = alexWithGifts(false);
        var bothGiven = alexWithGifts(true);

        assertThat(finalLeftOut.federalCredits().medicalExpenses()).isEqualTo(Money.of("4611"));
        assertThat(finalLeftOut.provincial().medicalExpenseAmount()).isEqualTo(Money.of("3060"));
        assertThat(finalLeftOut.findRightsOrThingsCredits().orElseThrow().medicalExpenses())
                .isEqualTo(Money.of("3107.14"));
        assertThat(Objects.requireNonNull(finalLeftOut.rightsOrThingsProvincial())
                        .medicalExpenseAmount())
                .isEqualTo(Money.of("3314.85"));
        assertThat(bothGiven.federalCredits().medicalExpenses()).isEqualTo(Money.of("5400"));
        assertThat(bothGiven.provincial().medicalExpenseAmount()).isEqualTo(Money.of("5400"));
        assertThat(bothGiven.findRightsOrThingsCredits().orElseThrow().medicalExpenses())
                .isEqualTo(Money.of("2318.14"));
        assertThat(Objects.requireNonNull(bothGiven.rightsOrThingsProvincial()).medicalExpenseAmount())
                .isEqualTo(Money.of("974.85"));
    }

    /**
     * Each gifts claim counts in s. 118.93's total at what it deducts (docs/model/personal-tax.md, Conventions, s.
     * 118.93's one total): the final return's given past its line 9 limit deducts to the limit. Worked by hand before the
     * engine ran. Alex as above, the gifts $22,100 own, the final return's gifts claim given $21,000 (it deducts $20,000,
     * its net income), the separate return's given $1,000 with line 33200 nil. One return ($120,000): $4,611 of listed
     * lines (Ontario $3,060), the gifts' credit $28 + 29% × $21,900 = $6,379 (Ontario $10.10 + 11.16% × $21,900 =
     * $2,454.14). The final return's $20,000: $28 + 29% × $19,800 = $5,770 (Ontario $2,219.78); the separate return's
     * $1,000: $28 + 29% × $800 = $260 (Ontario $99.38). The room $349 at 14%, $2,492.85 (Ontario $134.98 at 5.05%,
     * $2,672.87): the final return's line 33200 its own $5,400 of $7,103.85 (Ontario of $5,732.87). Counted at its
     * $21,000 as given ($6,060), the room would be $59, $421.42, and line 33200 $5,032.42.
     */
    @Test
    void eachGiftsClaimCountsAtWhatItDeducts() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(60)
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(SAM)
                                .amount(Money.of("6000"))
                                .build()))
                        .interestAndInvestmentIncome(Money.of("20000"))
                        .ownGifts(Money.of("22100"))
                        .giftsClaimed(Money.of("21000"))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("100000"))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .allowableMedicalExpenses(Money.ZERO)
                                        .provincialAllowableMedicalExpenses(Money.ZERO)
                                        .giftsClaimed(Money.of("1000"))
                                        .build())
                                .build())
                        .build()))
                .build();
        var tax = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(SAM))
                .tax();

        assertThat(tax.findAllowableDonations()).contains(Money.of("20000"));
        assertThat(tax.findRightsOrThingsDonations()).contains(Money.of("1000"));
        assertThat(tax.federalCredits().medicalExpenses()).isEqualTo(Money.of("5400"));
        assertThat(tax.provincial().medicalExpenseAmount()).isEqualTo(Money.of("5400"));
    }

    /**
     * s. 118.93's one total with the separate return's gifts left out (docs/model/personal-tax.md, Conventions, s.
     * 118.93's one total), worked by hand before the engine ran. Alex as above, the gifts the $2,000 own, the final
     * return's gifts claim given nil, the separate return's claims given with line 33200 nil (federal and Ontario) and
     * its gifts left out. One return: $4,611 of listed lines (Ontario $3,060), the gifts' credit $550 (Ontario $210.98).
     * The final return's lines left out come before the separate return's gifts: the room the gifts leave beside the
     * claims given (the final return's nil, the separate return's left out counted as none) is $550 at 14%, $3,928.57
     * (Ontario $210.98 at 5.05%, $4,177.82), so line 33200 takes its own $5,400 ($6,000 − 3% × $20,000) of $8,539.57
     * (Ontario $5,400 of $7,237.82). The separate return's gifts then take what the total leaves: federally $3,139.57
     * at 14%, $439.5398 of credit, $1,619.10 of gifts (14% × $200 + 29% × $1,419.10); Ontario's $1,837.82 at 5.05%,
     * $92.80991, $941.12 (5.05% × $200 + 11.16% × $741.12 = $92.808992; a cent more passes it): the lesser, $941.12.
     */
    @Test
    void theFinalReturnsLinesLeftOutComeBeforeTheSeparateReturnsGiftsLeftOut() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(60)
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(SAM)
                                .amount(Money.of("6000"))
                                .build()))
                        .interestAndInvestmentIncome(Money.of("20000"))
                        .ownGifts(Money.of("2000"))
                        .giftsClaimed(Money.ZERO)
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("100000"))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .allowableMedicalExpenses(Money.ZERO)
                                        .provincialAllowableMedicalExpenses(Money.ZERO)
                                        .build())
                                .build())
                        .build()))
                .build();
        var tax = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(SAM))
                .tax();

        assertThat(tax.federalCredits().medicalExpenses()).isEqualTo(Money.of("5400"));
        assertThat(tax.provincial().medicalExpenseAmount()).isEqualTo(Money.of("5400"));
        assertThat(tax.findRightsOrThingsDonations()).contains(Money.of("941.12"));
    }

    /**
     * The separate return's gifts left out are held to what s. 118.93's one total leaves, credits compared unrounded
     * with the room unrounded (docs/model/personal-tax.md, Conventions, s. 118.93's one total), worked by hand before
     * the engine ran. Alex as above with $20,020 of interest: the final return's line 33200 its own $6,000 − 3% ×
     * $20,020 = $5,399.40. Ontario's room after it: ($3,060 − $5,399.40) × 5.05% + $210.98 = $92.8403 of credit; the
     * gifts 5.05% × $200 + 11.16% × $741.40 = $92.84024 fit, a cent more ($92.841356) doesn't: $941.40 (federally
     * ($4,611 − $5,399.40) × 14% + $550 = $439.624, $1,619.39 of gifts, the larger). With the gifts' room rounded to an
     * amount first ($4,177.82) and turned back to a credit, ($3,060 − $5,399.40 + $4,177.82) × 5.05% = $92.84021, the
     * last cent wouldn't fit: $941.39.
     */
    @Test
    void theSeparateReturnsGiftsLeftOutFitTheTotalUnrounded() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(60)
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(SAM)
                                .amount(Money.of("6000"))
                                .build()))
                        .interestAndInvestmentIncome(Money.of("20020"))
                        .ownGifts(Money.of("2000"))
                        .giftsClaimed(Money.ZERO)
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("100000"))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .allowableMedicalExpenses(Money.ZERO)
                                        .provincialAllowableMedicalExpenses(Money.ZERO)
                                        .build())
                                .build())
                        .build()))
                .build();
        var tax = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(SAM))
                .tax();

        assertThat(tax.federalCredits().medicalExpenses()).isEqualTo(Money.of("5399.40"));
        assertThat(tax.provincial().medicalExpenseAmount()).isEqualTo(Money.of("5399.40"));
        assertThat(tax.findRightsOrThingsDonations()).contains(Money.of("941.40"));
    }

    /**
     * The gifts' room in s. 118.93's total is of every gift the one return could claim, the household's among them
     * (docs/model/personal-tax.md, Conventions, s. 118.93's one total: "the deceased's own gifts it could claim"), worked
     * by hand before the engine ran. Alex as above, single, the $2,000 the household's gifts (none own), every other
     * figure the same: no other return draws on the pool, so the one return claims all $2,000 and the working is the one
     * above: line 33200 its own $5,400 (of $8,539.57; Ontario of $7,237.82), the separate return's gifts $941.12. With
     * only the own gifts counted the room would be nil and line 33200 held to $4,611 (Ontario $3,060).
     */
    @Test
    void theGiftsRoomCountsTheHouseholdsGiftsTheOneReturnCouldClaim() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donations(Money.of("2000"))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(60)
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(SAM)
                                .amount(Money.of("6000"))
                                .build()))
                        .interestAndInvestmentIncome(Money.of("20000"))
                        .giftsClaimed(Money.ZERO)
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("100000"))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .allowableMedicalExpenses(Money.ZERO)
                                        .provincialAllowableMedicalExpenses(Money.ZERO)
                                        .build())
                                .build())
                        .build()))
                .build();
        var tax = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(SAM))
                .tax();

        assertThat(tax.federalCredits().medicalExpenses()).isEqualTo(Money.of("5400"));
        assertThat(tax.provincial().medicalExpenseAmount()).isEqualTo(Money.of("5400"));
        assertThat(tax.findRightsOrThingsDonations()).contains(Money.of("941.12"));
    }

    /**
     * The final return's claims left out are claimed in full up to one return's total (docs/model/personal-tax.md,
     * Conventions, s. 118.93's one total), worked by hand before the engine ran.
     * Alex, 50, with $10,000 of interest and $10,000 of medical expenses, dies June 30, 2026, owed $40,000 of salary,
     * the separate return elected; the final return's claims given with every line left out. One return (the $40,000 in
     * its income, $50,000): line 33200 $10,000 − 3% × $50,000 = $8,500, line 31260 $1,501: $10,001; Ontario's line
     * 58769 $8,500 (its $2,940 above 3%), no other line: $8,500. The final return's own (3% of its $10,000, $300): line
     * 33200 $9,700, line 31260 nil (no employment income on it). Federally $9,700 is within $10,001: the final return
     * claims $9,700, the separate return the $301 left, on its line 33200 (its line 31260 nil, the deceased's being
     * nil). Ontario's $9,700 passes $8,500: the final return claims $8,500, the separate return nil. Claimed in full
     * alone, Ontario's two returns would claim $1,200 past one return's and the request be refused.
     */
    @Test
    void finalReturnsClaimsLeftOutAreClaimedUpToOneReturnsTotal() {
        var alex = PersonId.of("alex");
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(alex)
                        .province(Province.ON)
                        .age(50)
                        .interestAndInvestmentIncome(Money.of("10000"))
                        .medicalExpenses(List.of(PersonalTaxRequest.MedicalExpense.builder()
                                .payerId(alex)
                                .amount(Money.of("10000"))
                                .build()))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("40000"))
                        .finalReturnClaims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                .build())
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .build())
                        .build()))
                .build();
        var tax = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(alex))
                .tax();
        var separate = tax.findRightsOrThingsCredits().orElseThrow();

        assertThat(tax.federalCredits().medicalExpenses()).isEqualTo(Money.of("9700"));
        assertThat(tax.provincial().medicalExpenseAmount()).isEqualTo(Money.of("8500"));
        assertThat(separate.medicalExpenses()).isEqualTo(Money.of("301"));
        assertThat(separate.canadaEmployment()).isEqualTo(Money.ZERO);
        assertThat(Objects.requireNonNull(tax.rightsOrThingsProvincial()).medicalExpenseAmount())
                .isEqualTo(Money.ZERO);
    }

    /** Nothing claimed on the final return: the separate return claims it all, so its tax is no more. */
    @Test
    void noneOnTheFinalReturnLeavesItToTheSeparateReturn() {
        var chosen = sam(null, null, true);
        var none = sam(
                PersonalTaxRequest.SeparateReturnClaims.builder()
                        .disabilityAmount(Money.ZERO)
                        .disabilityAmountTransferredFromDependant(Money.ZERO)
                        .provincialDisabilityAmount(Money.ZERO)
                        .provincialDisabilityAmountTransferredFromDependant(Money.ZERO)
                        .allowableMedicalExpenses(Money.ZERO)
                        .provincialAllowableMedicalExpenses(Money.ZERO)
                        .build(),
                null,
                true);

        assertThat(none.federalCredits().sum(CreditAmounts.DISABILITY_AMOUNTS)).isEqualTo(Money.ZERO);
        assertThat(none.findRightsOrThingsTax()
                        .orElseThrow()
                        .isGreaterThan(chosen.findRightsOrThingsTax().orElseThrow()))
                .isFalse();
    }

    /** An amount past what the final return may claim: refused on its field. */
    @Test
    void pastTheEntitlementRefused() {
        var past = claimed(sam(null, null, true)).toBuilder()
                .disabilityAmount(Money.of("1000000"))
                .build();

        assertThatThrownBy(() -> sam(past, null, true))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].finalReturnClaims.disabilityAmount");
    }

    /** Combined claims across both returns past s. 118.93's one-return credit total: refused on rightsOrThingsReturn.claims. */
    @Test
    void combinedClaimsPastSection11893CapRefused() {
        var fullDisability = PersonalTaxRequest.SeparateReturnClaims.builder()
                .disabilityAmount(Money.of("10000"))
                .provincialDisabilityAmount(Money.of("10000"))
                .allowableMedicalExpenses(Money.ZERO)
                .provincialAllowableMedicalExpenses(Money.ZERO)
                .build();

        assertThatThrownBy(() -> sam(fullDisability, fullDisability, true))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].rightsOrThingsReturn.claims")
                .hasMessageContaining("118.93");
    }

    /** Claiming 31600 without disability is statically refused on the field. */
    @Test
    void zeroEntitlementClaimStaticallyRefused() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(60)
                        .disability(false)
                        .interestAndInvestmentIncome(Money.of("30000"))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("20000"))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .disabilityAmount(Money.of("100"))
                                        .build())
                                .build())
                        .build()))
                .build();

        assertThatThrownBy(() -> calculator.calculate(normalizer.normalize(request)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].rightsOrThingsReturn.claims.disabilityAmount");
    }

    /** Splitting pension amount across final and separate returns within s. 118.93 cap is allowed. */
    @Test
    void separateReturnMayClaimOtherListedProvisionsWithinCap() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(66)
                        .rrifPayments(Money.of("20000"))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("25000"))
                        .finalReturnClaims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                .pensionAmount(Money.of("500"))
                                .provincialPensionAmount(Money.ZERO)
                                .build())
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .pensionAmount(Money.of("1500"))
                                        .provincialPensionAmount(Money.of("1000"))
                                        .build())
                                .build())
                        .build()))
                .build();
        var tax = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(SAM))
                .tax();

        assertThat(tax.federalCredits().pension()).isEqualTo(Money.of("500"));
        assertThat(tax.findRightsOrThingsTax()).isPresent();
    }

    /**
     * The final return's lines left out are claimed within what s. 118.93's one total leaves after the separate
     * return's claims given, whatever line the final return's claims given are of (docs/model/personal-tax.md,
     * Conventions, s. 118.93's one total, (ii)), worked by hand before the engine ran. Sam, 66, $20,000 of RRIF
     * payments, no medical expenses, owed $25,000 of salary; the final return's claims give only line 33200, nil; the
     * separate return's give line 31400 $2,000. One return: line 31400 $2,000 and line 31260 $1,501 (of the $25,000),
     * $3,501; the claim given leaves $1,501, which the final return's line 31400 takes of its own $2,000 (its line 31260
     * nil, no employment income on it, and so the separate return's). Claimed in full, $2,000, the two returns would
     * pass the total by $499 and the separate return's claims be refused.
     */
    @Test
    void theFinalReturnsLinesLeftOutMakeRoomForTheSeparateReturnsClaimsGiven() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(66)
                        .rrifPayments(Money.of("20000"))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("25000"))
                        .finalReturnClaims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                .allowableMedicalExpenses(Money.ZERO)
                                .provincialAllowableMedicalExpenses(Money.ZERO)
                                .build())
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .pensionAmount(Money.of("2000"))
                                        .build())
                                .build())
                        .build()))
                .build();
        var tax = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(SAM))
                .tax();

        assertThat(tax.federalCredits().pension()).isEqualTo(Money.of("1501"));
        assertThat(tax.findRightsOrThingsCredits().orElseThrow().pension()).isEqualTo(Money.of("2000"));
    }

    /**
     * The final return's gifts claim beside the separate return's counts to line 9's limit, its net income with every
     * claim another rule refuses read as none (docs/testing.md, Reference models: R0 and R1, "a refused claim is none
     * claimed"), worked by hand before the engine ran. Alex, 60, $20,000 of interest, $1,000 of it from abroad with
     * $150 of foreign tax paid, the s. 20(12) deduction given $151 (past the $150 paid: refused), $30,000 of own
     * gifts, dies June 30, 2026, owed $10,000 of salary; the final return's gifts claim $25,000, the separate return's
     * $10,100. Net income $20,000
     * with the deduction none: the final return's claim deducts $20,000, and the two take $30,100 of $30,000, so the
     * separate return's claim is refused. With the refused deduction taken, net income $19,849 and $29,949, it
     * wouldn't be.
     */
    @Test
    void theFinalReturnsGiftsLimitReadsNoRefusedClaim() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(60)
                        .interestAndInvestmentIncome(Money.of("20000"))
                        .foreignNonBusinessIncome(Money.of("1000"))
                        .foreignNonBusinessTaxPaid(Money.of("150"))
                        .foreignNonBusinessIncomeTaxDeducted(Money.of("151"))
                        .ownGifts(Money.of("30000"))
                        .giftsClaimed(Money.of("25000"))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("10000"))
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .giftsClaimed(Money.of("10100"))
                                        .build())
                                .build())
                        .build()))
                .build();

        assertThatThrownBy(() -> calculator.calculate(normalizer.normalize(request)))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].foreignNonBusinessIncomeTaxDeducted")
                .hasMessageContaining("people[0].rightsOrThingsReturn.claims.giftsClaimed");
    }

    /**
     * The separate return's gifts left out come before its listed lines left out (docs/model/personal-tax.md,
     * Conventions, s. 118.93's one total, (iii): "its gifts claim left out first ..., then its listed lines"), so they
     * claim what its federal tax can use before those lines' credits, as with the lines given nil; the lines then take
     * the rest of the total. Sam, 66, $5,000 of RRIF payments and $20,000 of interest, $10,000 of own gifts, the final
     * return's gifts claim $1,000, owed $30,000 of salary, both returns' claims given with every line left out: the
     * gifts' room (one return's credit on the $10,000 less the final return's on $1,000) leaves the separate return's
     * line 31400 its $2,000; its tax after the basic and age amounts can't use all $9,000 of gifts left, and its line
     * 31400's credit, claimed after the gifts, takes none of what they use. By hand, before the engine ran (2026: 14%,
     * a basic personal amount of $16,452, an age amount of $9,208 in full under $46,432 of the final return's net
     * income, gifts at 14% on the first $200 and 29% past it): the separate return's tax, 14% of $30,000, $4,200.00,
     * less 14% of $25,660, $3,592.40, is $607.60 (no Canada employment amount: the final return has no employment
     * income); the first $200 of gifts give $28.00, so the rest must give $579.60, $1,998.62 at 29% ($579.5998); the
     * least claim whose credit, to the cent, is $607.60 is a cent less, $2,198.61 ($28.00 + $579.5969), a cent under
     * it leaving a cent of tax ($607.594). The gifts' room is no bound here: one return's credit on $10,000, $2,870.00,
     * less the final return's on $1,000, $260.00.
     *
     * <p>Ontario's leg on the separate return ($30,000 taxable income, 5.05%): basic tax $1,515.00; non-refundable
     * amounts BPA $12,989 + age $6,342 + pension $1,796 = $21,127 at 5.05% ($1,066.91), plus gifts on $2,198.61
     * ($200 × 5.05% + $1,998.61 × 11.16% = $233.14), leaving $214.95 of basic tax, eliminated by Ontario's tax
     * reduction (2 × $300 = $600) — and no Ontario health premium applies to a separate s. 70(2) return (with pension
     * nil, basic tax $305.64 less reduction $294.36 = $11.28, eliminated by LIFT on $30,000 employment). So $2,198.61
     * leaves both federal and Ontario tax on the separate return at $0.00.
     */
    @Test
    void theSeparateReturnsGiftsLeftOutComeBeforeItsLines() {
        var leftOut =
                samsGifts(PersonalTaxRequest.SeparateReturnClaims.builder().build());
        var linesNil = samsGifts(PersonalTaxRequest.SeparateReturnClaims.builder()
                .allowableMedicalExpenses(Money.ZERO)
                .canadaEmploymentAmount(Money.ZERO)
                .pensionAmount(Money.ZERO)
                .provincialAllowableMedicalExpenses(Money.ZERO)
                .provincialPensionAmount(Money.ZERO)
                .build());

        var gifts = leftOut.findRightsOrThingsDonations().orElseThrow();
        assertThat(gifts).isEqualTo(linesNil.findRightsOrThingsDonations().orElseThrow());
        assertThat(gifts).isEqualTo(Money.of("2198.61"));
        assertThat(leftOut.findRightsOrThingsCredits().orElseThrow().pension()).isEqualTo(Money.of("2000"));
        assertThat(leftOut.findRightsOrThingsTax()).contains(Money.ZERO);
        assertThat(linesNil.findRightsOrThingsTax()).contains(Money.ZERO);
    }

    /**
     * Separate return tuition room reads the final return's s. 118.61(2)(b) room (ITA s. 70(2)(c)): 2026, $15,000 of
     * interest on the final return (taxed nil under the $16,452 basic personal amount, so tuition room is nil) beside
     * $40,000 of salary owed and a $10,000 federal tuition carry-forward given to the separate return. Refused on
     * {@code rightsOrThingsReturn.claims.tuitionAmount} because the final return's room is nil.
     */
    @Test
    void separateReturnTuitionRoomReadsFinalReturnsTax() {
        var request = normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(40)
                        .interestAndInvestmentIncome(Money.of("15000"))
                        .tuitionCarriedForward(Money.of("10000"))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("40000"))
                        .finalReturnClaims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                .tuitionAmount(Money.ZERO)
                                .build())
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .tuitionAmount(Money.of("10000"))
                                        .build())
                                .build())
                        .build()))
                .build());

        assertThatThrownBy(() -> calculator.calculate(request))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].rightsOrThingsReturn.claims.tuitionAmount");
    }

    /**
     * ITA s. 118.7 B(c) (line 31000) and Ontario TA 2007 s. 9(9) (ON428 line 58280) are part of s. 118.7 / s. 9(9), so
     * a deceased sole proprietor's self-employed base CPP credit is shared between the final and separate returns via
     * {@code cppEiAmounts} / {@code provincialCppEiAmounts} within one total (s. 118.93).
     */
    @Test
    void line31000AndOntarioLine58280SharedOnSeparateReturn() {
        var base = PersonalTaxRequest.Taxpayer.builder()
                .id(SAM)
                .province(Province.ON)
                .birthDate(LocalDate.parse("1986-01-15"))
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .businesses(List.of(PersonalTaxRequest.T2125
                        .builder()
                        .type(PersonalTaxRequest.T2125.Type.BUSINESS)
                        .grossSales(Money.of("12000"))
                        .build()))
                .employmentIncomeOwedAtDeath(Money.of("30000"));
        var allOnFinal = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(
                                        base.rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                                        .elected(true)
                                                        .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                                                .cppEiAmounts(Money.ZERO)
                                                                .provincialCppEiAmounts(Money.ZERO)
                                                                .build())
                                                        .build())
                                                .build()))
                                .build()))
                        .people()
                        .get(SAM))
                .tax();
        Money line31000 = allOnFinal.federalCredits().selfEmployedCppContributions();
        assertThat(line31000.isPositive()).isTrue();

        var movedToSeparate = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(base.finalReturnClaims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                                .cppEiAmounts(Money.ZERO)
                                                .provincialCppEiAmounts(Money.ZERO)
                                                .build())
                                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                                .elected(true)
                                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                                        .cppEiAmounts(line31000)
                                                        .provincialCppEiAmounts(line31000)
                                                        .build())
                                                .build())
                                        .build()))
                                .build()))
                        .people()
                        .get(SAM))
                .tax();

        assertThat(movedToSeparate.federalCredits().selfEmployedCppContributions())
                .isEqualTo(Money.ZERO);
        assertThat(movedToSeparate.findRightsOrThingsCredits().orElseThrow().selfEmployedCppContributions())
                .isEqualTo(line31000);
        assertThat(Objects.requireNonNull(movedToSeparate.rightsOrThingsProvincial())
                        .cppEiAmounts())
                .isEqualTo(line31000);
        assertThat(movedToSeparate.everyReturnsTax().isLessThan(allOnFinal.everyReturnsTax()))
                .isTrue();
    }

    /**
     * Brute-force cent-by-cent check for separate-return gifts left out: the calculator's chosen separate-return gifts
     * claim is the least claim (to the cent) that leaves the household's total tax least.
     */
    @Test
    void leastTaxSeparateReturnGiftsMatchesBruteForceEveryCent() {
        // Age 50 (no age amount): $16,552 salary owed in 2026 ($100 past 2026's $16,452 federal BPA, $14.00 federal
        // tax; Ontario basic tax $180.23 eliminated by $600 tax reduction), brute-force every cent from $0.00 to
        // $105.00.
        var base = PersonalTaxRequest.Taxpayer.builder()
                .id(SAM)
                .province(Province.ON)
                .age(50)
                .interestAndInvestmentIncome(Money.of("20000"))
                .ownGifts(Money.of("1000"))
                .giftsClaimed(Money.of("100"))
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentIncomeOwedAtDeath(Money.of("16552"))
                .finalReturnClaims(
                        PersonalTaxRequest.SeparateReturnClaims.builder().build());
        var chosenTax = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(
                                        base.rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                                        .elected(true)
                                                        .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                                                .build())
                                                        .build())
                                                .build()))
                                .build()))
                        .people()
                        .get(SAM))
                .tax();
        Money chosen = chosenTax.findRightsOrThingsDonations().orElseThrow();
        var baseTaxpayer = base.build();
        record CentResult(int cents, Money tax) {}
        var best = java.util.stream.IntStream.rangeClosed(0, 10_500)
                .parallel()
                .mapToObj(cents -> {
                    Money claim = Money.of(BigDecimal.valueOf(cents, 2));
                    var tax = Objects.requireNonNull(calculator
                                    .calculate(normalizer.normalize(PersonalTaxRequest.builder()
                                            .year(Year.of(2026))
                                            .people(List.of(baseTaxpayer.toBuilder()
                                                    .rightsOrThingsReturn(
                                                            PersonalTaxRequest.RightsOrThingsReturn.builder()
                                                                    .elected(true)
                                                                    .claims(
                                                                            PersonalTaxRequest.SeparateReturnClaims
                                                                                    .builder()
                                                                                    .giftsClaimed(claim)
                                                                                    .build())
                                                                    .build())
                                                    .build()))
                                            .build()))
                                    .people()
                                    .get(SAM))
                            .tax();
                    return new CentResult(cents, tax.everyReturnsTax());
                })
                .min(java.util.Comparator.comparing(CentResult::tax).thenComparingInt(CentResult::cents))
                .orElseThrow();
        assertThat(chosenTax.everyReturnsTax()).isEqualTo(best.tax());
        assertThat(chosen).isEqualTo(Money.of(BigDecimal.valueOf(best.cents(), 2)));
    }

    private PersonalTax samsGifts(PersonalTaxRequest.SeparateReturnClaims separate) {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(PersonalTaxRequest.Taxpayer.builder()
                        .id(SAM)
                        .province(Province.ON)
                        .age(66)
                        .rrifPayments(Money.of("5000"))
                        .interestAndInvestmentIncome(Money.of("20000"))
                        .ownGifts(Money.of("10000"))
                        .giftsClaimed(Money.of("1000"))
                        .dateOfDeath(LocalDate.parse("2026-06-30"))
                        .employmentIncomeOwedAtDeath(Money.of("30000"))
                        .finalReturnClaims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                .build())
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .claims(separate)
                                .build())
                        .build()))
                .build();
        return Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(request))
                        .people()
                        .get(SAM))
                .tax();
    }

    /**
     * ITA ss. 70(2)(c) and 114.2: Sam, 68, dies June 30, 2026 with $10,000 of GIS on the final return (already taxed
     * nil under the basic personal amount) and salary owed elected onto a separate return. At $30,000 owed, moving
     * $4,340 eliminates all tax on both returns (2026 federal BPA $16,452 + age amount $9,208 = $25,660); at $45,000
     * owed, leaving both returns' claims to the calculator moves the full $10,000 of line 25000 to the separate return,
     * saving both federal and Ontario tax compared with keeping line 25000 on the final return.
     */
    @Test
    void otherPaymentsDeductionMovesToSeparateReturnWhenFinalReturnIsUnderBpa() {
        var baseAt30k = PersonalTaxRequest.Taxpayer.builder()
                .id(SAM)
                .province(Province.ON)
                .age(68)
                .netFederalSupplements(Money.of("10000"))
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentIncomeOwedAtDeath(Money.of("30000"))
                .build();
        var at30k = calculator.optimized(normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(baseAt30k.toBuilder()
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .build())
                        .build()))
                .build()));
        var chosen30k = Objects.requireNonNull(at30k.result().people().get(SAM)).tax();
        assertThat(chosen30k.everyReturnsTax()).isEqualTo(Money.ZERO);
        assertThat(chosen30k.findRightsOrThingsOtherPaymentsDeduction()).contains(Money.of("4340"));
        assertThat(chosen30k.supplementsDeduction()).isEqualTo(Money.of("5660"));

        var base = baseAt30k.toBuilder()
                .employmentIncomeOwedAtDeath(Money.of("45000"))
                .build();
        var optimized = calculator.optimized(normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(base.toBuilder()
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .build())
                        .build()))
                .build()));
        var chosen =
                Objects.requireNonNull(optimized.result().people().get(SAM)).tax();
        var allOnFinal = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(base.toBuilder()
                                        .finalReturnClaims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                                .otherPaymentsDeduction(Money.of("10000"))
                                                .build())
                                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                                .elected(true)
                                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                                        .otherPaymentsDeduction(Money.ZERO)
                                                        .build())
                                                .build())
                                        .build()))
                                .build()))
                        .people()
                        .get(SAM))
                .tax();

        assertThat(chosen.supplementsDeduction()).isNull();
        assertThat(chosen.findRightsOrThingsOtherPaymentsDeduction()).contains(Money.of("10000"));
        assertThat(chosen.everyReturnsTax().isLessThan(allOnFinal.everyReturnsTax()))
                .isTrue();
        assertThat(ElectingPersonalTaxCalculatorTest.asFiled(calculator.calculate(optimized.request())))
                .isEqualTo(ElectingPersonalTaxCalculatorTest.asFiled(optimized.result()));
    }

    /**
     * ITA ss. 70(2)(c), 110(1)(f)(i), 110(1)(h), and 114.2: $20,000 of U.S. social security benefits received
     * continuously since before 1996 ($3,000 treaty-exempt 15% + $7,000 s. 110(1)(h) 35%) split across final and
     * separate returns, refused per line past entitlement and refused across returns past s. 114.2's one-return total.
     */
    @Test
    void usSocialSecurityDeductionsSplitAcrossReturnsAndCappedBySection114_2() {
        var base = PersonalTaxRequest.Taxpayer.builder()
                .id(SAM)
                .province(Province.ON)
                .age(68)
                .usSocialSecurityBenefits(Money.of("20000"))
                .usSocialSecurityBenefitsSinceBefore1996(true)
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentIncomeOwedAtDeath(Money.of("45000"))
                .build();
        var explicit = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(base.toBuilder()
                                        .finalReturnClaims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                                .treatyExemptDeduction(Money.of("1000"))
                                                .usSocialSecurityDeduction(Money.of("2000"))
                                                .build())
                                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                                .elected(true)
                                                .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                                        .treatyExemptDeduction(Money.of("2000"))
                                                        .usSocialSecurityDeduction(Money.of("5000"))
                                                        .build())
                                                .build())
                                        .build()))
                                .build()))
                        .people()
                        .get(SAM))
                .tax();

        assertThat(explicit.usSocialSecurityDeduction()).isEqualTo(Money.of("2000"));
        assertThat(explicit.additionalDeductions()).isEqualTo(Money.of("3000"));
        assertThat(explicit.findRightsOrThingsTreatyExemptDeduction()).contains(Money.of("2000"));
        assertThat(explicit.findRightsOrThingsUsSocialSecurityDeduction()).contains(Money.of("5000"));

        // Over s. 114.2 combined cap ($14,000 > $10,000), each line within entitlement: refused on claims.
        assertThatThrownBy(() -> calculator.calculate(normalizer.normalize(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(base.toBuilder()
                                .finalReturnClaims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .treatyExemptDeduction(Money.of("2000"))
                                        .usSocialSecurityDeduction(Money.of("5000"))
                                        .build())
                                .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                        .elected(true)
                                        .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                                .treatyExemptDeduction(Money.of("2000"))
                                                .usSocialSecurityDeduction(Money.of("5000"))
                                                .build())
                                        .build())
                                .build()))
                        .build())))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].rightsOrThingsReturn.claims");

        // Per-line refusals past entitlement on final and separate returns.
        assertThatThrownBy(() -> calculator.calculate(normalizer.normalize(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(base.toBuilder()
                                .finalReturnClaims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .treatyExemptDeduction(Money.of("3000.01"))
                                        .build())
                                .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                        .elected(true)
                                        .build())
                                .build()))
                        .build())))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].finalReturnClaims.treatyExemptDeduction");

        assertThatThrownBy(() -> calculator.calculate(normalizer.normalize(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(base.toBuilder()
                                .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                        .elected(true)
                                        .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                                .usSocialSecurityDeduction(Money.of("7000.01"))
                                                .build())
                                        .build())
                                .build()))
                        .build())))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].rightsOrThingsReturn.claims.usSocialSecurityDeduction");

        // Left to the calculator: moves all $10,000 ($3,000 + $7,000) to the separate return.
        var optimized = calculator.optimized(normalizer.normalize(PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(base.toBuilder()
                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                .elected(true)
                                .build())
                        .build()))
                .build()));
        var chosen =
                Objects.requireNonNull(optimized.result().people().get(SAM)).tax();
        assertThat(chosen.findRightsOrThingsTreatyExemptDeduction()).contains(Money.of("3000"));
        assertThat(chosen.findRightsOrThingsUsSocialSecurityDeduction()).contains(Money.of("7000"));
        assertThat(chosen.additionalDeductions()).isNull();
    }

    /**
     * ITA s. 114.2: when the separate return's income would push OAS recovery past OAS into GIS on one combined
     * return, reducing line 25000 (s. 110(1)(f)) on that counterfactual, the two returns' combined line 25000 is
     * capped at that lower one-return amount even if the separate return claims $0.
     */
    @Test
    void section114_2CapsOtherPaymentsDeductionWhenOneReturnTriggersOasRecovery() {
        var base = PersonalTaxRequest.Taxpayer.builder()
                .id(SAM)
                .province(Province.ON)
                .age(68)
                .interestAndInvestmentIncome(Money.of("135000"))
                .oasPension(Money.of("9000"))
                .netFederalSupplements(Money.of("5000"))
                .dateOfDeath(LocalDate.parse("2026-06-30"))
                .employmentIncomeOwedAtDeath(Money.of("30000"))
                .build();
        // Final return ($149,000): OAS recovery = 15% * ($149,000 - $95,323) = $8,051.55 (< $9,000 OAS), so line
        // 25000 is $5,000. One return ($179,000): OAS recovery = 15% * ($179,000 - $95,323) = $12,551.55, exceeding
        // $9,000 OAS by $3,551.55 and cutting line 25000 to $1,448.45.
        var oneReturn = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(base.toBuilder()
                                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                                .elected(false)
                                                .build())
                                        .build()))
                                .build()))
                        .people()
                        .get(SAM))
                .tax();
        Money oneReturnLine25000 = Objects.requireNonNull(oneReturn.supplementsDeduction());
        assertThat(oneReturnLine25000).isEqualTo(Money.of("1448.45"));

        // Default convention with empty finalReturnClaims caps the combined line 25000 at oneReturn's $1,448.45.
        var byConvention = Objects.requireNonNull(calculator
                        .calculate(normalizer.normalize(PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(base.toBuilder()
                                        .finalReturnClaims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                                .build())
                                        .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                                .elected(true)
                                                .build())
                                        .build()))
                                .build()))
                        .people()
                        .get(SAM))
                .tax();
        Money finalLine25000 =
                byConvention.supplementsDeduction() == null ? Money.ZERO : byConvention.supplementsDeduction();
        assertThat(finalLine25000.plus(
                        byConvention.findRightsOrThingsOtherPaymentsDeduction().orElse(Money.ZERO)))
                .isEqualTo(oneReturnLine25000);

        // Explicitly claiming the final return's full $5,000 is refused under s. 114.2.
        assertThatThrownBy(() -> calculator.calculate(normalizer.normalize(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(base.toBuilder()
                                .finalReturnClaims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                        .otherPaymentsDeduction(Money.of("5000"))
                                        .build())
                                .rightsOrThingsReturn(PersonalTaxRequest.RightsOrThingsReturn.builder()
                                        .elected(true)
                                        .claims(PersonalTaxRequest.SeparateReturnClaims.builder()
                                                .otherPaymentsDeduction(Money.ZERO)
                                                .build())
                                        .build())
                                .build()))
                        .build())))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].rightsOrThingsReturn.claims");
    }

    /** Given without the separate return elected: refused. */
    @Test
    void withoutTheSeparateReturnRefused() {
        var claims = claimed(sam(null, null, true));

        assertThatThrownBy(() -> sam(claims, null, false))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("people[0].finalReturnClaims");
    }
}
