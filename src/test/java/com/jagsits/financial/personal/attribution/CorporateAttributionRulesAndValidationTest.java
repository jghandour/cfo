package com.jagsits.financial.personal.attribution;

import static com.jagsits.financial.common.DividendType.CAPITAL;
import static com.jagsits.financial.common.DividendType.ELIGIBLE;
import static com.jagsits.financial.common.DividendType.NON_ELIGIBLE;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import jakarta.validation.ConstraintValidatorContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.Arrays;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Covers calculator edge paths, {@link Designation}, and validator branches (including incomplete-request guards) for
 * {@code personal.attribution} (corporate attribution).
 */
class CorporateAttributionRulesAndValidationTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final LocalDate JAN_1 = LocalDate.parse("2026-01-01");
    private static final LocalDate JUN_1 = LocalDate.parse("2026-06-01");
    private static final LocalDate DEC_31 = LocalDate.parse("2026-12-31");

    @Test
    void calculatorBoundariesExchangesLoansSpecifiedIndividualAndDeemedDividend() {
        // 1) deemedDividend (s. 84(3)): paid > PUC, paid == PUC, paid < PUC
        assertThat(CorporateAttributionTestUtils.CALCULATOR.deemedDividend(Money.of(1_000), Money.of(400)))
                .isEqualTo(Money.of(600));
        assertThat(CorporateAttributionTestUtils.CALCULATOR.deemedDividend(Money.of(400), Money.of(400)))
                .isEqualTo(Money.ZERO);
        assertThat(CorporateAttributionTestUtils.CALCULATOR.deemedDividend(Money.of(200), Money.of(400)))
                .isEqualTo(Money.ZERO);

        // 2) Transfer mid-year with excludedConsideration exchange (ignored) vs non-excluded exchange (reduces),
        //    s. 84 deemed dividend (ignored in (f)), specifiedShareholder exact 10% vs 9.9%,
        //    and specifiedIndividual age-17 boundary (born 2009-01-01 turns 17 IN 2026 -> needs resident parent;
        //    born 2008-12-31 turned 17 BEFORE 2026 -> specified individual even with noParentResidentInCanada=true)
        var request = CorporateAttributionRequest.builder()
                .year(YEAR)
                .interestReceived(Money.ZERO)
                .periods(List.of(CorporateAttributionRequest.Period.builder()
                        .startDate(JAN_1)
                        .endDate(DEC_31)
                        .prescribedRate(Rate.of("0.04"))
                        .build()))
                .transfer(CorporateAttributionRequest.Transfer.builder()
                        .date(LocalDate.parse("2026-06-30"))
                        .fairMarketValue(Money.of(100_000))
                        .consideration(Money.of(20_000))
                        .exchanges(List.of(
                                CorporateAttributionRequest.Receipt.builder()
                                        .date(LocalDate.parse("2026-07-31"))
                                        .fairMarketValue(Money.of(50_000))
                                        .excludedConsideration(true)
                                        .build(),
                                CorporateAttributionRequest.Receipt.builder()
                                        .date(LocalDate.parse("2026-09-30"))
                                        .fairMarketValue(Money.of(30_000))
                                        .excludedConsideration(false)
                                        .build()))
                        .build())
                .dividendsOnShares(List.of(CorporateAttributionRequest.Dividend.builder()
                        .amount(Money.of(1_000))
                        .type(ELIGIBLE)
                        .deemedBySection84(true)
                        .build()))
                .persons(List.of(
                        CorporateAttributionRequest.Person.builder()
                                .id(PersonId.of("below10"))
                                .birthDate(LocalDate.parse("2015-01-01"))
                                .sharesOwned(List.of(CorporateAttributionRequest.SharesOwned.builder()
                                        .owned(new BigDecimal("9"))
                                        .issued(new BigDecimal("100"))
                                        .build()))
                                .splitIncomeDividends(List.of(CorporateAttributionRequest.Dividend.builder()
                                        .amount(Money.of(500))
                                        .type(NON_ELIGIBLE)
                                        .build()))
                                .build(),
                        CorporateAttributionRequest.Person.builder()
                                .id(PersonId.of("jan1Age17NoParent"))
                                .birthDate(LocalDate.parse("2009-01-01"))
                                .noParentResidentInCanada(true)
                                .sharesOwned(List.of(CorporateAttributionRequest.SharesOwned.builder()
                                        .owned(new BigDecimal("10"))
                                        .issued(new BigDecimal("100"))
                                        .build()))
                                .splitIncomeDividends(List.of(CorporateAttributionRequest.Dividend.builder()
                                        .amount(Money.of(500))
                                        .type(NON_ELIGIBLE)
                                        .build()))
                                .build(),
                        CorporateAttributionRequest.Person.builder()
                                .id(PersonId.of("dec31Age17NoParent"))
                                .birthDate(LocalDate.parse("2008-12-31"))
                                .noParentResidentInCanada(true)
                                .sharesOwned(List.of(CorporateAttributionRequest.SharesOwned.builder()
                                        .owned(new BigDecimal("10"))
                                        .issued(new BigDecimal("100"))
                                        .build()))
                                .splitIncomeDividends(List.of(CorporateAttributionRequest.Dividend.builder()
                                        .amount(Money.of(100))
                                        .type(ELIGIBLE)
                                        .build()))
                                .build(),
                        CorporateAttributionRequest.Person.builder()
                                .id(PersonId.of("nonResident"))
                                .birthDate(LocalDate.parse("2015-01-01"))
                                .notResidentInCanada(true)
                                .sharesOwned(List.of(CorporateAttributionRequest.SharesOwned.builder()
                                        .owned(new BigDecimal("10"))
                                        .issued(new BigDecimal("100"))
                                        .build()))
                                .splitIncomeDividends(List.of(CorporateAttributionRequest.Dividend.builder()
                                        .amount(Money.of(500))
                                        .type(NON_ELIGIBLE)
                                        .build()))
                                .build()))
                .build();

        var response = CorporateAttributionTestUtils.calculate(request);
        assertThat(response.dividendsOnShares()).isEqualTo(Money.ZERO);
        // Only dec31Age17NoParent qualifies as specifiedIndividual: 100 * 1.38 = 138
        assertThat(response.splitIncome()).isEqualTo(Money.of(138));
        // Jul 1 - Sep 30 = 92 days on $80,000; Oct 1 - Dec 31 = 92 days on $50,000; at 4% / 365:
        // (80000*92 + 50000*92) * 0.04 / 365 = 130000 * 92 * 0.04 / 365 = 1,310.6849... -> 1,310.68
        assertThat(response.prescribedInterest()).isEqualTo(Money.of("1310.68"));
        assertThat(response.deemedInterest()).isEqualTo(Money.of("1172.68"));
        assertThat(response.engine().tablesUsed()).isEqualTo(CorporateAttributionTestUtils.CALCULATOR.tablesUsed(YEAR));

        // 3) Capital dividend reaches GrossUps.rate(CAPITAL) if unvalidated
        var capitalDivReq = CorporateAttributionRequest.builder()
                .year(YEAR)
                .loan(CorporateAttributionRequest.Loan.builder().build())
                .dividendsOnShares(List.of(CorporateAttributionRequest.Dividend.builder()
                        .amount(Money.of(100))
                        .type(CAPITAL)
                        .build()))
                .build();
        assertThatThrownBy(() -> CorporateAttributionTestUtils.CALCULATOR.calculate(capitalDivReq))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CorporateAttributionTestUtils.NORMALIZER.normalize(capitalDivReq))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void designationHelpersCoverSpouseLivingApartNieceAndBoundaries() {
        var spouseApart = CorporateAttributionRequest.Person.builder()
                .id(PersonId.of("spouse"))
                .birthDate(LocalDate.parse("1990-01-01"))
                .spousePeriods(List.of(CorporateAttributionRequest.Dates.builder()
                        .startDate(LocalDate.parse("2026-03-01"))
                        .endDate(LocalDate.parse("2026-10-31"))
                        .build()))
                .livingApartPeriods(List.of(CorporateAttributionRequest.Dates.builder()
                        .startDate(LocalDate.parse("2026-06-01"))
                        .endDate(LocalDate.parse("2026-08-31"))
                        .build()))
                .build();

        int underAge = CorporateAttributionTestUtils.RULES.getDesignatedPersonUnderAge();
        assertThat(Designation.designatedOn(spouseApart, LocalDate.parse("2026-07-01"), underAge))
                .isTrue();
        assertThat(Designation.attributedOn(spouseApart, LocalDate.parse("2026-07-01"), underAge))
                .isFalse();
        assertThat(Designation.attributedOn(spouseApart, LocalDate.parse("2026-04-01"), underAge))
                .isTrue();
        assertThat(Designation.attributedBetween(
                        spouseApart, LocalDate.parse("2026-01-01"), LocalDate.parse("2026-02-28"), underAge))
                .isFalse();
        assertThat(Designation.attributedBetween(
                        spouseApart, LocalDate.parse("2026-01-01"), LocalDate.parse("2026-03-01"), underAge))
                .isTrue();
        assertThat(Designation.attributedBetween(
                        spouseApart, LocalDate.parse("2026-06-01"), LocalDate.parse("2026-08-31"), underAge))
                .isFalse();
        assertThat(Designation.attributedBetween(
                        spouseApart, LocalDate.parse("2026-06-01"), LocalDate.parse("2026-09-01"), underAge))
                .isTrue();

        var armsLengthStranger = CorporateAttributionRequest.Person.builder()
                .id(PersonId.of("stranger"))
                .birthDate(LocalDate.parse("2015-01-01"))
                .atArmsLength(true)
                .nieceOrNephew(false)
                .build();
        assertThat(Designation.designatedOn(armsLengthStranger, JUN_1, underAge))
                .isFalse();
        assertThat(Designation.attributedOn(armsLengthStranger, JUN_1, underAge))
                .isFalse();

        var armsLengthNiece = armsLengthStranger.toBuilder().nieceOrNephew(true).build();
        assertThat(Designation.designatedOn(armsLengthNiece, JUN_1, underAge)).isTrue();
        assertThat(Designation.attributedOn(armsLengthNiece, JUN_1, underAge)).isTrue();
        // 18th birthday boundary (Interpretation Act s. 30): not under 18 on 18th birthday
        assertThat(Designation.designatedOn(armsLengthNiece, LocalDate.parse("2032-12-31"), underAge))
                .isTrue();
        assertThat(Designation.designatedOn(armsLengthNiece, LocalDate.parse("2033-01-01"), underAge))
                .isFalse();
    }

    @Test
    void validatorsRejectInvalidInputsAndAcceptIncompleteRequestsBeforeFieldValidation() {
        var ctx = Mockito.mock(ConstraintValidatorContext.class, Mockito.RETURNS_DEEP_STUBS);

        // TransferOrLoan: null, neither, both
        var transferOrLoan = new TransferOrLoan.Validator();
        assertThat(transferOrLoan.isValid(null, ctx)).isTrue();
        var neither = CorporateAttributionRequest.builder().year(YEAR).build();
        assertThatThrownBy(() -> CorporateAttributionTestUtils.NORMALIZER.normalize(neither))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains("transfer"));
        var both = CorporateAttributionRequest.builder()
                .year(YEAR)
                .transfer(CorporateAttributionRequest.Transfer.builder()
                        .date(JAN_1)
                        .fairMarketValue(Money.of(1_000))
                        .build())
                .loan(CorporateAttributionRequest.Loan.builder().build())
                .build();
        assertThatThrownBy(() -> CorporateAttributionTestUtils.NORMALIZER.normalize(both))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains("transfer"));

        // TaxableDividend: null accepted, CAPITAL rejected
        var taxableDiv = new TaxableDividend.Validator();
        assertThat(taxableDiv.isValid(null, ctx)).isTrue();
        assertThat(taxableDiv.isValid(ELIGIBLE, ctx)).isTrue();
        assertThat(taxableDiv.isValid(CAPITAL, ctx)).isFalse();

        // CorporateAttributionRequest.yearsRead with null year
        assertThat(CorporateAttributionRequest.builder().year(null).build().yearsRead())
                .isEmpty();

        // PeriodsInTheYear: invalid periods on root, spousePeriods, livingApartPeriods
        var badPeriods = CorporateAttributionRequest.builder()
                .year(YEAR)
                .loan(CorporateAttributionRequest.Loan.builder().build())
                .periods(List.of(
                        CorporateAttributionRequest.Period.builder()
                                .startDate(LocalDate.parse("2025-12-01"))
                                .endDate(JUN_1)
                                .prescribedRate(Rate.of("0.03"))
                                .build(),
                        CorporateAttributionRequest.Period.builder()
                                .startDate(JUN_1)
                                .endDate(LocalDate.parse("2027-01-01"))
                                .prescribedRate(Rate.of("0.03"))
                                .build(),
                        CorporateAttributionRequest.Period.builder()
                                .startDate(DEC_31)
                                .endDate(JUN_1)
                                .prescribedRate(Rate.of("0.03"))
                                .build()))
                .persons(List.of(CorporateAttributionRequest.Person.builder()
                        .id(PersonId.of("p"))
                        .birthDate(LocalDate.parse("1990-01-01"))
                        .spousePeriods(List.of(
                                CorporateAttributionRequest.Dates.builder()
                                        .startDate(JAN_1)
                                        .endDate(JUN_1)
                                        .build(),
                                CorporateAttributionRequest.Dates.builder()
                                        .startDate(JUN_1)
                                        .endDate(DEC_31)
                                        .build()))
                        .livingApartPeriods(List.of(CorporateAttributionRequest.Dates.builder()
                                .startDate(DEC_31)
                                .endDate(JAN_1)
                                .build()))
                        .build()))
                .build();
        assertThatThrownBy(() -> CorporateAttributionTestUtils.NORMALIZER.normalize(badPeriods))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains(
                                        "periods[0].startDate",
                                        "periods[1].startDate",
                                        "periods[2].startDate",
                                        "persons[0].spousePeriods[1].startDate",
                                        "persons[0].livingApartPeriods[0].startDate"));

        // PeriodsInTheYear incomplete-request null guards
        var periodsValidator = new PeriodsInTheYear.Validator();
        assertThat(periodsValidator.isValid(null, ctx)).isTrue();
        assertThat(periodsValidator.isValid(
                        CorporateAttributionRequest.builder().year(null).build(), ctx))
                .isTrue();
        var incomplete = CorporateAttributionRequest.builder()
                .year(YEAR)
                .periods(Arrays.asList(
                        null,
                        CorporateAttributionRequest.Period.builder()
                                .startDate(null)
                                .endDate(DEC_31)
                                .prescribedRate(Rate.ZERO)
                                .build(),
                        CorporateAttributionRequest.Period.builder()
                                .startDate(JAN_1)
                                .endDate(null)
                                .prescribedRate(Rate.ZERO)
                                .build()))
                .persons(Arrays.asList(
                        null,
                        CorporateAttributionRequest.Person.builder()
                                .id(PersonId.of("x"))
                                .birthDate(LocalDate.parse("1990-01-01"))
                                .spousePeriods(Arrays.asList(
                                        null,
                                        CorporateAttributionRequest.Dates.builder()
                                                .startDate(null)
                                                .endDate(DEC_31)
                                                .build()))
                                .livingApartPeriods(Arrays.asList(
                                        null,
                                        CorporateAttributionRequest.Dates.builder()
                                                .startDate(JAN_1)
                                                .endDate(null)
                                                .build()))
                                .build()))
                .build();
        assertThat(periodsValidator.isValid(incomplete, ctx)).isTrue();

        var jsonNullLists = Json.mapper().readValue("""
                        {
                          "year": 2026,
                          "periods": null,
                          "persons": null
                        }
                        """, CorporateAttributionRequest.class);
        assertThat(periodsValidator.isValid(jsonNullLists, ctx)).isTrue();

        // Negative interestReceived
        var negativeInterest = CorporateAttributionRequest.builder()
                .year(YEAR)
                .interestReceived(Money.of(-200))
                .loan(CorporateAttributionRequest.Loan.builder().build())
                .build();
        assertThatThrownBy(() -> CorporateAttributionTestUtils.NORMALIZER.normalize(negativeInterest))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .contains(
                                        new ValidationError("interestReceived", "must be greater than or equal to 0")));
    }
}
