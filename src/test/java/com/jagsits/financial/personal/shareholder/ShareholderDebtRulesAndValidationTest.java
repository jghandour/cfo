package com.jagsits.financial.personal.shareholder;

import static com.jagsits.financial.personal.shareholder.ShareholderDebtTestUtils.END;
import static com.jagsits.financial.personal.shareholder.ShareholderDebtTestUtils.START;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AdvanceId;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.Arrays;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Covers PrescribedRates helpers, calculator edge paths, and validator branches (including incomplete-request guards)
 * for {@code personal.shareholder}.
 */
class ShareholderDebtRulesAndValidationTest implements WithAssertions {

    @Test
    void prescribedRatesHighestInSpansAndFirstDay() {
        var rates = PrescribedRates.builder()
                .status(ReferenceTable.Status.VERIFIED)
                .sources(List.of())
                .rates(List.of(
                        PrescribedRates.DatedRate.builder()
                                .from(LocalDate.parse("2025-01-01"))
                                .rate(Rate.of("0.04"))
                                .build(),
                        PrescribedRates.DatedRate.builder()
                                .from(LocalDate.parse("2026-04-01"))
                                .rate(Rate.of("0.05"))
                                .build(),
                        PrescribedRates.DatedRate.builder()
                                .from(LocalDate.parse("2026-07-01"))
                                .rate(Rate.of("0.03"))
                                .build(),
                        PrescribedRates.DatedRate.builder()
                                .from(LocalDate.parse("2026-10-01"))
                                .rate(Rate.of("0.07"))
                                .build(),
                        PrescribedRates.DatedRate.builder()
                                .from(LocalDate.parse("2027-01-01"))
                                .rate(Rate.of("0.06"))
                                .build()))
                .build();

        assertThat(rates.firstDay()).isEqualTo(LocalDate.parse("2025-01-01"));
        assertThat(rates.highestIn(Year.of(2026))).isEqualTo(Rate.of("0.07"));
        assertThat(rates.highestIn(Year.of(2025))).isEqualTo(Rate.of("0.04"));

        // rateDays across multiple quarterly rate changes (90d@4% + 91d@5% + 92d@3% + 92d@7%)
        var rateDays = rates.rateDays(Money.of(10_000), LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-31"));
        // 10000 * (90*0.04 + 91*0.05 + 92*0.03 + 92*0.07) = 10000 * (3.6 + 4.55 + 2.76 + 6.44) = 173,500
        assertThat(rateDays.toMoney(com.jagsits.financial.common.form.Precision.CENTS, java.math.RoundingMode.HALF_UP))
                .isEqualTo(Money.of(173_500));

        var spans = rates.spans(LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-31"));
        assertThat(spans)
                .containsExactly(
                        PrescribedRates.Span.builder()
                                .start(LocalDate.parse("2026-01-01"))
                                .end(LocalDate.parse("2026-03-31"))
                                .rate(Rate.of("0.04"))
                                .build(),
                        PrescribedRates.Span.builder()
                                .start(LocalDate.parse("2026-04-01"))
                                .end(LocalDate.parse("2026-06-30"))
                                .rate(Rate.of("0.05"))
                                .build(),
                        PrescribedRates.Span.builder()
                                .start(LocalDate.parse("2026-07-01"))
                                .end(LocalDate.parse("2026-09-30"))
                                .rate(Rate.of("0.03"))
                                .build(),
                        PrescribedRates.Span.builder()
                                .start(LocalDate.parse("2026-10-01"))
                                .end(LocalDate.parse("2026-12-31"))
                                .rate(Rate.of("0.07"))
                                .build());

        assertThat(ShareholderDebtTestUtils.CALCULATOR.tablesUsed(Year.of(2026)))
                .isEqualTo(ShareholderDebtTestUtils.RATES.used());
    }

    @Test
    void datedWithinRunRejectsInvalidDatesAndSeriesBoundaries() {
        // startDate before PrescribedRates.firstDay() (2006-01-01) is refused; 2006-01-01 itself is accepted
        var beforeFirstRate = ShareholderDebtRequest.builder()
                .startDate(LocalDate.parse("2005-12-31"))
                .endDate(LocalDate.parse("2006-12-31"))
                .advances(List.of(ShareholderDebtRequest.Advance.builder()
                        .year(Year.of(2005))
                        .amount(Money.of(1_000))
                        .build()))
                .build();
        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(beforeFirstRate))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .containsExactly(ValidationError.of(
                                        "startDate",
                                        "must be on or after 2006-01-01: the prescribed rates CRA publishes start"
                                                + " then (s. 80.4(2))")));
        assertThatCode(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(
                        beforeFirstRate.withStartDate(LocalDate.parse("2006-01-01"))))
                .doesNotThrowAnyException();

        // endDate before startDate + callDate outside [start, end]
        var badRange = ShareholderDebtRequest.builder()
                .startDate(LocalDate.parse("2026-06-01"))
                .endDate(LocalDate.parse("2026-01-01"))
                .callDate(LocalDate.parse("2026-03-01"))
                .build();
        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(badRange))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains("endDate", "callDate"));

        var callBeforeStart = ShareholderDebtRequest.builder()
                .startDate(START)
                .endDate(END)
                .callDate(LocalDate.parse("2025-12-31"))
                .build();
        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(callBeforeStart))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains("callDate"));

        var callAfterEnd = ShareholderDebtRequest.builder()
                .startDate(START)
                .endDate(END)
                .callDate(LocalDate.parse("2027-01-01"))
                .build();
        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(callAfterEnd))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains("callDate"));

        // Undated series borrowing, undated future-year advance, repayment before start
        var badEntries = ShareholderDebtRequest.builder()
                .startDate(START)
                .endDate(END)
                .lenderTaxYearEnd(MonthDay.parse("--12-31"))
                .advances(List.of(
                        ShareholderDebtRequest.Advance.builder()
                                .year(Year.of(2025))
                                .amount(Money.of(1_000))
                                .partOfASeries(true)
                                .build(),
                        ShareholderDebtRequest.Advance.builder()
                                .year(Year.of(2027))
                                .amount(Money.of(1_000))
                                .build()))
                .repayments(List.of(ShareholderDebtRequest.Repayment.builder()
                        .date(LocalDate.parse("2025-12-01"))
                        .amount(Money.of(500))
                        .build()))
                .build();
        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(badEntries))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains("advances[0].date", "advances[1].year", "repayments[0].date"));

        // Series borrowing whose own s. 15(2.6) window closes before the later series repayment -> both unreplaced
        var expiredBorrowing = ShareholderDebtRequest.builder()
                .startDate(LocalDate.parse("2024-01-01"))
                .endDate(LocalDate.parse("2026-12-31"))
                .advances(List.of(
                        ShareholderDebtRequest.Advance.builder()
                                .year(Year.of(2023))
                                .amount(Money.of(5_000))
                                .build(),
                        ShareholderDebtRequest.Advance.builder()
                                .year(Year.of(2024))
                                .date(LocalDate.parse("2024-06-01"))
                                .amount(Money.of(5_000))
                                .partOfASeries(true)
                                .build()))
                .repayments(List.of(ShareholderDebtRequest.Repayment.builder()
                        .date(LocalDate.parse("2026-06-01"))
                        .amount(Money.of(5_000))
                        .partOfASeries(true)
                        .build()))
                .build();
        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(expiredBorrowing))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains("advances[1].amount", "repayments[0].partOfASeries"));

        // Series repayment exceeding cumulative actual advances lent by that day is refused by RepaidNoMoreThanOwed
        var overRepaidSeries = ShareholderDebtRequest.builder()
                .startDate(START)
                .endDate(END)
                .advances(List.of(
                        ShareholderDebtRequest.Advance.builder()
                                .year(Year.of(2026))
                                .date(START)
                                .amount(Money.of(10_000))
                                .build(),
                        ShareholderDebtRequest.Advance.builder()
                                .year(Year.of(2026))
                                .date(LocalDate.parse("2026-06-15"))
                                .amount(Money.of(15_000))
                                .partOfASeries(true)
                                .build()))
                .repayments(List.of(ShareholderDebtRequest.Repayment.builder()
                        .date(LocalDate.parse("2026-06-01"))
                        .amount(Money.of(15_000))
                        .partOfASeries(true)
                        .build()))
                .build();
        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(overRepaidSeries))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("repayments"));
    }

    @Test
    void calculatorEdgePathsZeroOwedCallAndPreStartFilteredEntries() {
        // Call when nothing is owed -> no repayment emitted
        var emptyCall = ShareholderDebtRequest.builder()
                .startDate(START)
                .endDate(END)
                .callDate(LocalDate.parse("2026-06-01"))
                .build();
        var emptyResponse = ShareholderDebtTestUtils.CALCULATOR.calculate(emptyCall);
        assertThat(emptyResponse.repayments()).isEmpty();
        assertThat(emptyResponse.benefits()).isEmpty();

        // Repayment before startDate, series borrowing outside [start, ends], interestPaid for another year
        var withExtra = ShareholderDebtRequest.builder()
                .startDate(START)
                .endDate(END)
                .callDate(LocalDate.parse("2026-06-30"))
                .advances(List.of(
                        ShareholderDebtRequest.Advance.builder()
                                .id(AdvanceId.of("a1"))
                                .year(Year.of(2025))
                                .amount(Money.of(10_000))
                                .build(),
                        ShareholderDebtRequest.Advance.builder()
                                .year(Year.of(2025))
                                .date(LocalDate.parse("2025-12-15"))
                                .amount(Money.of(1_000))
                                .partOfASeries(true)
                                .build(),
                        ShareholderDebtRequest.Advance.builder()
                                .year(Year.of(2026))
                                .date(LocalDate.parse("2026-08-01"))
                                .amount(Money.of(1_000))
                                .partOfASeries(true)
                                .build()))
                .repayments(List.of(
                        ShareholderDebtRequest.Repayment.builder()
                                .date(LocalDate.parse("2025-12-20"))
                                .amount(Money.of(500))
                                .build(),
                        ShareholderDebtRequest.Repayment.builder()
                                .date(LocalDate.parse("2026-08-15"))
                                .amount(Money.of(500))
                                .build()))
                .interestPaid(List.of(ShareholderDebtRequest.InterestPaid.builder()
                        .year(Year.of(2025))
                        .date(LocalDate.parse("2026-01-15"))
                        .amount(Money.of(100))
                        .build()))
                .build();
        var resp = ShareholderDebtTestUtils.CALCULATOR.calculate(withExtra);
        assertThat(resp.repayments()).hasSize(1);
        assertThat(resp.repayments().getFirst().called()).isTrue();
        assertThat(resp.repayments().getFirst().amount()).isEqualTo(Money.of(10_000));
        assertThat(resp.withAmountsTaken(List.of()).advances()).isEqualTo(resp.advances());

        // Same-day advance, repayment, and call exercises Step.order() (Lent=0, Repaid=1, Called=2) and named==0
        var sameDayCall = ShareholderDebtRequest.builder()
                .startDate(START)
                .endDate(END)
                .callDate(LocalDate.parse("2026-06-01"))
                .advances(List.of(ShareholderDebtRequest.Advance.builder()
                        .id(AdvanceId.of("first"))
                        .year(Year.of(2026))
                        .date(LocalDate.parse("2026-06-01"))
                        .amount(Money.of(10_000))
                        .build()))
                .repayments(List.of(ShareholderDebtRequest.Repayment.builder()
                        .date(LocalDate.parse("2026-06-01"))
                        .amount(Money.of(4_000))
                        .advanceId(AdvanceId.of("first"))
                        .build()))
                .build();
        var sameDayResp = ShareholderDebtTestUtils.CALCULATOR.calculate(sameDayCall);
        assertThat(sameDayResp.repayments())
                .extracting(ShareholderDebtResponse.Repayment::amount, ShareholderDebtResponse.Repayment::called)
                .containsExactly(tuple(Money.of(4_000), false), tuple(Money.of(6_000), true));

        // Out-of-order series entries sorted chronologically in unreplacedInSeries
        var outOfOrderSeries = ShareholderDebtRequest.builder()
                .startDate(START)
                .endDate(END)
                .advances(List.of(
                        ShareholderDebtRequest.Advance.builder()
                                .year(Year.of(2025))
                                .amount(Money.of(5_000))
                                .build(),
                        ShareholderDebtRequest.Advance.builder()
                                .year(Year.of(2026))
                                .date(LocalDate.parse("2026-08-01"))
                                .amount(Money.of(3_000))
                                .partOfASeries(true)
                                .build(),
                        ShareholderDebtRequest.Advance.builder()
                                .year(Year.of(2026))
                                .date(LocalDate.parse("2026-03-01"))
                                .amount(Money.of(2_000))
                                .partOfASeries(true)
                                .build()))
                .repayments(List.of(
                        ShareholderDebtRequest.Repayment.builder()
                                .date(LocalDate.parse("2026-07-01"))
                                .amount(Money.of(3_000))
                                .partOfASeries(true)
                                .build(),
                        ShareholderDebtRequest.Repayment.builder()
                                .date(LocalDate.parse("2026-02-01"))
                                .amount(Money.of(2_000))
                                .partOfASeries(true)
                                .build()))
                .build();
        assertThat(outOfOrderSeries.unreplacedInSeries().borrowings()).isEmpty();
        assertThat(outOfOrderSeries.unreplacedInSeries().repayments()).isEmpty();

        // Connection with affiliated=true alone is subject
        assertThat(ShareholderDebtRequest.Connection.builder()
                        .affiliated(true)
                        .build()
                        .isSubject())
                .isTrue();

        // RepaymentWindows with repayment naming an advance not yet lent on that day
        var later = ShareholderDebtRequest.Advance.builder()
                .id(AdvanceId.of("later"))
                .year(Year.of(2026))
                .date(LocalDate.parse("2026-09-01"))
                .amount(Money.of(5_000))
                .build();
        var earlyRep = ShareholderDebtRequest.Repayment.builder()
                .date(LocalDate.parse("2026-03-01"))
                .amount(Money.of(1_000))
                .advanceId(AdvanceId.of("later"))
                .build();
        var namedMap = RepaymentWindows.namedOwed(List.of(later), List.of(earlyRep));
        assertThat(namedMap.get(earlyRep)).isEqualTo(Money.ZERO);
        var owed = RepaymentWindows.owedAtClose(List.of(later), List.of(earlyRep), namedMap, START, null);
        assertThat(owed).containsExactly(Money.of(5_000));
    }

    @Test
    void validatorsAcceptIncompleteRequestsBeforeFieldValidation() {
        var dated = new DatedWithinRun.Validator(ShareholderDebtTestUtils.RATES);
        assertThat(dated.isValid(null, null)).isTrue();
        assertThat(dated.isValid(
                        ShareholderDebtRequest.builder()
                                .startDate(null)
                                .endDate(END)
                                .build(),
                        null))
                .isTrue();
        assertThat(dated.isValid(
                        ShareholderDebtRequest.builder()
                                .startDate(START)
                                .endDate(null)
                                .build(),
                        null))
                .isTrue();

        var withNulls = ShareholderDebtRequest.builder()
                .startDate(START)
                .endDate(END)
                .advances(Arrays.asList(
                        null,
                        ShareholderDebtRequest.Advance.builder()
                                .year(null)
                                .amount(null)
                                .partOfASeries(true)
                                .build(),
                        ShareholderDebtRequest.Advance.builder()
                                .year(Year.of(2026))
                                .date(LocalDate.parse("2026-03-01"))
                                .amount(null)
                                .partOfASeries(true)
                                .build()))
                .repayments(Arrays.asList(
                        null,
                        ShareholderDebtRequest.Repayment.builder()
                                .date(null)
                                .amount(null)
                                .partOfASeries(true)
                                .build(),
                        ShareholderDebtRequest.Repayment.builder()
                                .date(LocalDate.parse("2026-03-01"))
                                .amount(null)
                                .partOfASeries(true)
                                .build()))
                .build();
        assertThat(withNulls.unreplacedInSeries().borrowings()).isEmpty();
        assertThat(withNulls.unreplacedInSeries().repayments()).isEmpty();

        var named = new AdvancesNamed.Validator();
        assertThat(named.isValid(null, null)).isTrue();
        var namedProblems = AdvancesNamed.Validator.check(
                Arrays.asList(
                        null,
                        ShareholderDebtRequest.Advance.builder()
                                .id(AdvanceId.of("x"))
                                .year(Year.of(2026))
                                .amount(Money.of(100))
                                .build()),
                Arrays.asList(
                        null,
                        ShareholderDebtRequest.Repayment.builder()
                                .date(null)
                                .amount(Money.of(100))
                                .advanceId(AdvanceId.of("x"))
                                .build()));
        assertThat(namedProblems.none()).isTrue();

        var repaid = new RepaidNoMoreThanOwed.Validator();
        assertThat(repaid.isValid(null, null)).isTrue();
        assertThat(repaid.isValid(withNulls, null)).isTrue();
        var missingRepDate = ShareholderDebtRequest.builder()
                .startDate(START)
                .endDate(END)
                .advances(List.of(ShareholderDebtRequest.Advance.builder()
                        .year(Year.of(2025))
                        .amount(Money.of(100))
                        .build()))
                .repayments(List.of(ShareholderDebtRequest.Repayment.builder()
                        .date(null)
                        .amount(Money.of(50))
                        .build()))
                .build();
        assertThat(repaid.isValid(missingRepDate, null)).isTrue();

        // RepaidNoMoreThanOwed with valid advances and a null repayment / repayment with null amount
        var nullRepayment = ShareholderDebtRequest.builder()
                .startDate(START)
                .endDate(END)
                .advances(List.of(ShareholderDebtRequest.Advance.builder()
                        .year(Year.of(2025))
                        .amount(Money.of(100))
                        .build()))
                .repayments(Arrays.asList(
                        null,
                        ShareholderDebtRequest.Repayment.builder()
                                .date(START)
                                .amount(null)
                                .build()))
                .build();
        assertThat(repaid.isValid(nullRepayment, null)).isTrue();
        var nullRepAmount = ShareholderDebtRequest.builder()
                .startDate(START)
                .endDate(END)
                .advances(List.of(ShareholderDebtRequest.Advance.builder()
                        .year(Year.of(2025))
                        .amount(Money.of(100))
                        .build()))
                .repayments(List.of(ShareholderDebtRequest.Repayment.builder()
                        .date(START)
                        .amount(null)
                        .build()))
                .build();
        assertThat(repaid.isValid(nullRepAmount, null)).isTrue();

        // DatedWithinRun with a valid dated series advance whose amount is non-null vs null startDate/endDate on
        // unreplacedInSeries
        var noStart = ShareholderDebtRequest.builder()
                .startDate(null)
                .endDate(null)
                .advances(List.of(ShareholderDebtRequest.Advance.builder()
                        .year(Year.of(2026))
                        .date(START)
                        .amount(Money.of(100))
                        .partOfASeries(true)
                        .build()))
                .repayments(List.of(ShareholderDebtRequest.Repayment.builder()
                        .date(START)
                        .amount(Money.of(100))
                        .partOfASeries(true)
                        .build()))
                .build();
        assertThat(noStart.unreplacedInSeries().borrowings()).isEmpty();

        // AdvancesNamed / RepaidNoMoreThanOwed / DatedWithinRun via JSON with null lists
        var jsonNullAdvances = Json.mapper()
                .readValue(
                        "{\"startDate\":\"2026-01-01\",\"endDate\":\"2026-12-31\",\"advances\":null,\"repayments\":[]}",
                        ShareholderDebtRequest.class);
        var jsonNullRepayments = Json.mapper()
                .readValue(
                        "{\"startDate\":\"2026-01-01\",\"endDate\":\"2026-12-31\",\"advances\":[],\"repayments\":null}",
                        ShareholderDebtRequest.class);
        assertThat(named.isValid(jsonNullAdvances, null)).isTrue();
        assertThat(named.isValid(jsonNullRepayments, null)).isTrue();
        assertThat(repaid.isValid(jsonNullAdvances, null)).isTrue();
        assertThat(repaid.isValid(jsonNullRepayments, null)).isTrue();
        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(withNulls))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(jsonNullAdvances))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> ShareholderDebtTestUtils.NORMALIZER.normalize(jsonNullRepayments))
                .isInstanceOf(InvalidRequestException.class);

        // Actual debt repays no more than lent (series advance covers non-series repayment), but withoutSeries() does
        var seriesOnlyExceeds = ShareholderDebtRequest.builder()
                .startDate(START)
                .endDate(END)
                .advances(List.of(ShareholderDebtRequest.Advance.builder()
                        .year(Year.of(2026))
                        .date(LocalDate.parse("2026-01-10"))
                        .amount(Money.of(10_000))
                        .partOfASeries(true)
                        .build()))
                .repayments(List.of(ShareholderDebtRequest.Repayment.builder()
                        .date(LocalDate.parse("2026-02-10"))
                        .amount(Money.of(5_000))
                        .partOfASeries(false)
                        .build()))
                .build();
        assertThat(seriesOnlyExceeds.repaysMoreThanLent()).isTrue();
    }
}
