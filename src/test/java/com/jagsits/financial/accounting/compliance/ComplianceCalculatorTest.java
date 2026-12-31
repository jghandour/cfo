package com.jagsits.financial.accounting.compliance;

import com.jagsits.financial.accounting.compliance.ComplianceRequest.DividendEvent;
import com.jagsits.financial.accounting.compliance.ComplianceRequest.EstateFreezeEvent;
import com.jagsits.financial.accounting.compliance.ComplianceRequest.FreezeType;
import com.jagsits.financial.accounting.compliance.ComplianceRequest.RedemptionEvent;
import com.jagsits.financial.accounting.compliance.ComplianceRequest.WindUpEvent;
import com.jagsits.financial.accounting.compliance.ComplianceRequest.WindUpType;
import com.jagsits.financial.accounting.compliance.ComplianceResponse.FilingRequirement;
import com.jagsits.financial.accounting.compliance.ComplianceResponse.FilingType;
import com.jagsits.financial.accounting.compliance.ComplianceResponse.MinuteBookEntry;
import com.jagsits.financial.accounting.compliance.ComplianceResponse.MinuteBookEntryType;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.TimeLimitsTestUtils;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class ComplianceCalculatorTest implements WithAssertions {

    private static final ComplianceBeanConfig CONFIG = new ComplianceBeanConfig();
    private static final OntarioComplianceBeanConfig ONTARIO = new OntarioComplianceBeanConfig();
    private static final ComplianceCalculator CALCULATOR = CONFIG.complianceCalculator(
            CONFIG.provincialCompliances(List.of(ONTARIO.ontarioCompliance())),
            CONFIG.complianceTables(ReferenceDataTestUtils.of()),
            TimeLimitsTestUtils.of(),
            "test");
    private static final ComplianceNormalizer NORMALIZER =
            CONFIG.complianceNormalizer(ValidatorTestUtils.of(CALCULATOR));

    @Test
    void minimalYearProducesT2AnnualIscReviewAndReportsUsedTables() {
        var request = ComplianceRequest.builder()
                .province(Province.ON)
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .specifiedForeignPropertyCost(Money.of(100_000)) // exactly $100k does not trigger T1135
                .hasShareholdersTenPercentOrMore(false)
                .hasRelatedOrAssociatedCorporations(false)
                .build();

        var response = CALCULATOR.evaluate(NORMALIZER.normalize(request));

        assertThat(response.filings()).extracting(FilingRequirement::type).containsExactly(FilingType.T2_RETURN);
        assertThat(response.filings().getFirst().due().dueDate()).isEqualTo(LocalDate.parse("2027-06-30"));
        assertThat(response.filings().getFirst().due().paymentDate()).isEqualTo(LocalDate.parse("2027-06-30"));
        assertThat(response.minuteBookEntries())
                .extracting(MinuteBookEntry::type)
                .containsExactly(MinuteBookEntryType.ISC_REGISTER_ANNUAL_REVIEW);
        assertThat(response.engine().tables())
                .extracting(t -> t.type())
                .contains(ReferenceTable.Type.CORPORATE_TAX_PAYMENTS, ReferenceTable.Type.HOLIDAYS);
        assertThat(Engine.of("test", CALCULATOR.tablesUsed(Year.of(2026))).tables())
                .extracting(t -> t.type())
                .contains(ReferenceTable.Type.CORPORATE_TAX_PAYMENTS, ReferenceTable.Type.HOLIDAYS);
    }

    @Test
    void triggersSchedules50And9AndT1135AboveThreshold() {
        var request = ComplianceRequest.builder()
                .province(Province.ON)
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .specifiedForeignPropertyCost(Money.of("100000.01"))
                .hasShareholdersTenPercentOrMore(true)
                .hasRelatedOrAssociatedCorporations(true)
                .build();

        var response = CALCULATOR.evaluate(NORMALIZER.normalize(request));

        assertThat(response.filings())
                .extracting(FilingRequirement::type)
                .containsExactly(
                        FilingType.T2_RETURN, FilingType.T2_SCHEDULE_50, FilingType.T2_SCHEDULE_9, FilingType.T1135);
        assertThat(response.filings().getLast().section()).isEqualTo("233.3(1), (3)");
    }

    @Test
    void handlesDividendsAcrossCalendarYearsHolidayAdjustmentAndDeduplication() {
        // Non-calendar fiscal year spanning 2025 and 2026, including cross-year payable/paid and holiday adjustment
        var request = ComplianceRequest.builder()
                .province(Province.ON)
                .taxYearStart(LocalDate.parse("2025-07-01"))
                .taxYearEnd(LocalDate.parse("2026-06-30"))
                .hasShareholdersTenPercentOrMore(false)
                .dividends(List.of(
                        // Paid in 2025 -> 2026-02-28 (Saturday stays Saturday)
                        DividendEvent.builder()
                                .type(DividendType.NON_ELIGIBLE)
                                .payableDate(LocalDate.parse("2025-12-15"))
                                .amount(Money.of(40_000))
                                .build(),
                        // Declared Dec 2025, paid Jan 2026 -> 2026 T5 (2027-02-28 Sunday -> 2027-03-01 Monday)
                        DividendEvent.builder()
                                .type(DividendType.ELIGIBLE)
                                .payableDate(LocalDate.parse("2025-12-28"))
                                .paidDate(LocalDate.parse("2026-01-05"))
                                .amount(Money.of(30_000))
                                .build(),
                        // Omitted paidDate on ELIGIBLE -> uses payableDate
                        DividendEvent.builder()
                                .type(DividendType.ELIGIBLE)
                                .payableDate(LocalDate.parse("2026-03-10"))
                                .amount(Money.of(10_000))
                                .build(),
                        // CAPITAL paid earlier than payable
                        DividendEvent.builder()
                                .type(DividendType.CAPITAL)
                                .payableDate(LocalDate.parse("2026-05-15"))
                                .paidDate(LocalDate.parse("2026-05-10"))
                                .amount(Money.of(20_000))
                                .build(),
                        // CAPITAL payable earlier than paid
                        DividendEvent.builder()
                                .type(DividendType.CAPITAL)
                                .payableDate(LocalDate.parse("2026-06-01"))
                                .paidDate(LocalDate.parse("2026-06-05"))
                                .amount(Money.of(10_000))
                                .build(),
                        // CAPITAL with omitted paidDate (tie)
                        DividendEvent.builder()
                                .type(DividendType.CAPITAL)
                                .payableDate(LocalDate.parse("2026-06-20"))
                                .amount(Money.of(5_000))
                                .build()))
                .redemptions(List.of(RedemptionEvent.builder()
                        .date(LocalDate.parse("2026-04-01"))
                        .redemptionProceeds(Money.of(10_000))
                        .paidUpCapital(Money.of(100)) // deduplicates with 2026 dividend T5
                        .build()))
                .build();

        var response = CALCULATOR.evaluate(NORMALIZER.normalize(request));

        var t5s = response.filings().stream()
                .filter(f -> f.type() == FilingType.T5_SLIPS_AND_SUMMARY)
                .toList();
        assertThat(t5s).hasSize(2);
        assertThat(t5s.get(0).calendarYear()).isEqualTo(Year.of(2025));
        assertThat(t5s.get(0).due().dueDate()).isEqualTo(LocalDate.parse("2026-02-28"));
        assertThat(t5s.get(0).due().paymentDate()).isEqualTo(LocalDate.parse("2026-02-28"));
        assertThat(t5s.get(1).calendarYear()).isEqualTo(Year.of(2026));
        assertThat(t5s.get(1).due().dueDate()).isEqualTo(LocalDate.parse("2027-02-28"));
        assertThat(t5s.get(1).due().paymentDate()).isEqualTo(LocalDate.parse("2027-03-01"));

        assertThat(response.filings())
                .filteredOn(f -> f.type() == FilingType.T2054)
                .extracting(FilingRequirement::eventDate)
                .containsExactly(
                        LocalDate.parse("2026-05-10"), LocalDate.parse("2026-06-01"), LocalDate.parse("2026-06-20"));
        assertThat(response.minuteBookEntries())
                .filteredOn(e -> e.type() == MinuteBookEntryType.ELIGIBLE_DIVIDEND_DESIGNATION)
                .extracting(MinuteBookEntry::eventDate)
                .containsExactly(LocalDate.parse("2026-01-05"), LocalDate.parse("2026-03-10"));
        assertThat(response.minuteBookEntries())
                .filteredOn(e -> e.type() == MinuteBookEntryType.CAPITAL_DIVIDEND_ELECTION)
                .hasSize(3)
                .allSatisfy(e -> {
                    assertThat(e.act()).isEqualTo(Act.INCOME_TAX_REGULATIONS);
                    assertThat(e.section()).isEqualTo("2101(b), (c), (d)");
                });
        assertThat(response.minuteBookEntries())
                .filteredOn(e -> e.type() == MinuteBookEntryType.DIVIDEND_DECLARATION_AND_SOLVENCY)
                .hasSize(6)
                .allSatisfy(e -> assertThat(e.act()).isEqualTo(Act.ONTARIO_BUSINESS_CORPORATIONS_ACT));
    }

    @Test
    void handlesRedemptionsLeapYearT5AndPucOnlyRedemptions() {
        var request = ComplianceRequest.builder()
                .province(Province.ON)
                .taxYearStart(LocalDate.parse("2027-01-01"))
                .taxYearEnd(LocalDate.parse("2027-12-31"))
                .hasShareholdersTenPercentOrMore(false)
                .redemptions(List.of(
                        RedemptionEvent.builder()
                                .date(LocalDate.parse("2027-04-01"))
                                .redemptionProceeds(Money.of(50_000))
                                .paidUpCapital(Money.of(100))
                                .build(),
                        RedemptionEvent.builder()
                                .date(LocalDate.parse("2027-06-01"))
                                .redemptionProceeds(Money.of(1_000))
                                .paidUpCapital(Money.of(1_000)) // no deemed dividend
                                .build()))
                .build();

        var response = CALCULATOR.evaluate(NORMALIZER.normalize(request));

        // 2028 is a leap year -> T5 due Feb 29, 2028 (Tuesday)
        assertThat(response.filings())
                .filteredOn(f -> f.type() == FilingType.T5_SLIPS_AND_SUMMARY)
                .singleElement()
                .satisfies(f -> {
                    assertThat(f.due().dueDate()).isEqualTo(LocalDate.parse("2028-02-29"));
                    assertThat(f.due().paymentDate()).isEqualTo(LocalDate.parse("2028-02-29"));
                });
        // 1 annual ISC review + 3 OBCA entries per redemption = 7 entries
        assertThat(response.minuteBookEntries()).hasSize(7);
    }

    @Test
    void handlesEstateFreezesWindUpRoutesAndPreVsPostDiscontinuanceT5s() {
        // s. 85 freeze + VOLUNTARY_WINDING_UP + pre- and post-discontinuance dividends
        var s85Request = ComplianceRequest.builder()
                .province(Province.ON)
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .hasShareholdersTenPercentOrMore(false)
                .dividends(List.of(
                        DividendEvent.builder()
                                .type(DividendType.NON_ELIGIBLE)
                                .payableDate(LocalDate.parse("2026-08-01")) // before discontinuance -> 30-day rule
                                .amount(Money.of(10_000))
                                .build(),
                        DividendEvent.builder()
                                .type(DividendType.NON_ELIGIBLE)
                                .payableDate(LocalDate.parse("2026-12-20")) // after discontinuance -> standard Feb 28
                                .amount(Money.of(5_000))
                                .build()))
                .estateFreeze(EstateFreezeEvent.builder()
                        .type(FreezeType.SECTION_85)
                        .date(LocalDate.parse("2026-05-01"))
                        .build())
                .windUp(WindUpEvent.builder()
                        .type(WindUpType.VOLUNTARY_WINDING_UP)
                        .resolutionDate(LocalDate.parse("2026-10-01"))
                        .discontinuanceDate(LocalDate.parse("2026-11-15"))
                        .build())
                .build();

        var s85Response = CALCULATOR.evaluate(NORMALIZER.normalize(s85Request));
        assertThat(s85Response.filings())
                .filteredOn(f -> f.type() == FilingType.T2057)
                .singleElement()
                .satisfies(f -> {
                    assertThat(f.form()).isEqualTo(Form.T2057);
                    assertThat(f.due().dueDate()).isEqualTo(LocalDate.parse("2027-04-30"));
                });
        var t5s = s85Response.filings().stream()
                .filter(f -> f.type() == FilingType.T5_SLIPS_AND_SUMMARY)
                .toList();
        assertThat(t5s).hasSize(2);
        assertThat(t5s.get(0).due().dueDate()).isEqualTo(LocalDate.parse("2026-12-15"));
        assertThat(t5s.get(0).section()).isEqualTo("201(1)(a), 205(2)");
        assertThat(t5s.get(1).due().dueDate()).isEqualTo(LocalDate.parse("2027-02-28"));
        assertThat(t5s.get(1).section()).isEqualTo("201(1)(a), 205(1)");

        assertThat(s85Response.minuteBookEntries())
                .extracting(MinuteBookEntry::type)
                .contains(
                        MinuteBookEntryType.ARTICLES_OF_AMENDMENT_SPECIAL_RESOLUTION,
                        MinuteBookEntryType.SHARE_EXCHANGE_DIRECTORS_RESOLUTION,
                        MinuteBookEntryType.SHARE_CERTIFICATES_ISSUANCE,
                        MinuteBookEntryType.ISC_REGISTER_UPDATE,
                        MinuteBookEntryType.VOLUNTARY_WINDING_UP_SPECIAL_RESOLUTION,
                        MinuteBookEntryType.VOLUNTARY_WINDING_UP_DIRECTOR_NOTICE);
        assertThat(s85Response.minuteBookEntries())
                .filteredOn(e -> e.type() == MinuteBookEntryType.ISC_REGISTER_UPDATE)
                .singleElement()
                .satisfies(e -> assertThat(e.due().dueDate()).isEqualTo(LocalDate.parse("2026-05-16")));
        assertThat(s85Response.minuteBookEntries())
                .filteredOn(e -> e.type() == MinuteBookEntryType.VOLUNTARY_WINDING_UP_DIRECTOR_NOTICE)
                .singleElement()
                .satisfies(e -> assertThat(e.due().dueDate()).isEqualTo(LocalDate.parse("2026-10-11")));

        // s. 86 freeze (no T2057) + VOLUNTARY_DISSOLUTION + discontinuance after standard Feb 28 due date
        var s86Request = ComplianceRequest.builder()
                .province(Province.ON)
                .taxYearStart(LocalDate.parse("2025-09-01"))
                .taxYearEnd(LocalDate.parse("2026-08-31"))
                .hasShareholdersTenPercentOrMore(false)
                .dividends(List.of(DividendEvent.builder()
                        .type(DividendType.NON_ELIGIBLE)
                        .payableDate(LocalDate.parse("2025-11-01"))
                        .amount(Money.of(5_000))
                        .build()))
                .estateFreeze(EstateFreezeEvent.builder()
                        .type(FreezeType.SECTION_86)
                        .date(LocalDate.parse("2026-02-01"))
                        .build())
                .windUp(WindUpEvent.builder()
                        .resolutionDate(LocalDate.parse("2026-08-01"))
                        .discontinuanceDate(LocalDate.parse("2026-08-31"))
                        .build())
                .build();

        var s86Response = CALCULATOR.evaluate(NORMALIZER.normalize(s86Request));
        assertThat(s86Response.filings())
                .filteredOn(f -> f.type() == FilingType.T2057)
                .isEmpty();
        assertThat(s86Response.filings())
                .filteredOn(f -> f.type() == FilingType.T5_SLIPS_AND_SUMMARY)
                .singleElement()
                .satisfies(f -> {
                    assertThat(f.due().dueDate()).isEqualTo(LocalDate.parse("2026-02-28"));
                    assertThat(f.section()).isEqualTo("201(1)(a), 205(1)");
                });
        assertThat(s86Response.minuteBookEntries())
                .extracting(MinuteBookEntry::type)
                .contains(MinuteBookEntryType.VOLUNTARY_DISSOLUTION_AUTHORIZATION)
                .doesNotContain(MinuteBookEntryType.VOLUNTARY_WINDING_UP_SPECIAL_RESOLUTION);

        // s. 85 freeze where T2 due date is earlier than individual April 30 + explicit earliestPartyFilingDueDate
        var earlyT2 = ComplianceRequest.builder()
                .province(Province.ON)
                .taxYearStart(LocalDate.parse("2025-10-01"))
                .taxYearEnd(LocalDate.parse("2026-09-30"))
                .hasShareholdersTenPercentOrMore(false)
                .estateFreeze(EstateFreezeEvent.builder()
                        .type(FreezeType.SECTION_85)
                        .date(LocalDate.parse("2026-09-15"))
                        .build())
                .build();
        assertThat(CALCULATOR.evaluate(NORMALIZER.normalize(earlyT2)).filings())
                .filteredOn(f -> f.type() == FilingType.T2057)
                .singleElement()
                .satisfies(f -> assertThat(f.due().dueDate()).isEqualTo(LocalDate.parse("2027-03-30")));

        var explicitDue = earlyT2.withEstateFreeze(EstateFreezeEvent.builder()
                .type(FreezeType.SECTION_85)
                .date(LocalDate.parse("2026-09-15"))
                .earliestPartyFilingDueDate(LocalDate.parse("2027-02-15"))
                .build());
        assertThat(CALCULATOR.evaluate(NORMALIZER.normalize(explicitDue)).filings())
                .filteredOn(f -> f.type() == FilingType.T2057)
                .singleElement()
                .satisfies(f -> assertThat(f.due().dueDate()).isEqualTo(LocalDate.parse("2027-02-15")));
    }

    @Test
    void validatesDatesFiscalLengthAndNullFields() {
        var reversed = ComplianceRequest.builder()
                .province(Province.ON)
                .taxYearStart(LocalDate.parse("2026-12-31"))
                .taxYearEnd(LocalDate.parse("2026-01-01"))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(reversed))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("taxYearEnd"));

        var tooLong = ComplianceRequest.builder()
                .province(Province.ON)
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(LocalDate.parse("2027-01-15"))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(tooLong))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("taxYearEnd"));

        assertThatThrownBy(
                        () -> NORMALIZER.normalize(ComplianceRequest.builder().build()))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactlyInAnyOrder("taxYearStart", "taxYearEnd"));

        assertThat(new ValidComplianceDates.Validator().isValid(null, null)).isTrue();

        var outOfRangeEvents = ComplianceRequest.builder()
                .province(Province.ON)
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .dividends(List.of(DividendEvent.builder()
                        .type(DividendType.NON_ELIGIBLE)
                        .payableDate(LocalDate.parse("2025-12-31"))
                        .amount(Money.of(1_000))
                        .build()))
                .redemptions(List.of(RedemptionEvent.builder()
                        .date(LocalDate.parse("2027-01-01"))
                        .redemptionProceeds(Money.of(1_000))
                        .paidUpCapital(Money.of(100))
                        .build()))
                .estateFreeze(EstateFreezeEvent.builder()
                        .type(FreezeType.SECTION_86)
                        .date(LocalDate.parse("2025-12-15"))
                        .build())
                .windUp(WindUpEvent.builder()
                        .type(WindUpType.VOLUNTARY_DISSOLUTION)
                        .resolutionDate(LocalDate.parse("2027-02-01"))
                        .build())
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(outOfRangeEvents))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactlyInAnyOrder(
                                        "dividends[0].payableDate",
                                        "redemptions[0].date",
                                        "estateFreeze.date",
                                        "windUp.resolutionDate"));

        var nullListsAndAfterEnd = ComplianceRequest.builder()
                .province(Province.ON)
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .dividends(List.of(DividendEvent.builder()
                        .type(DividendType.NON_ELIGIBLE)
                        .payableDate(LocalDate.parse("2027-01-01"))
                        .amount(Money.of(1_000))
                        .build()))
                .redemptions(List.of(RedemptionEvent.builder()
                        .date(LocalDate.parse("2025-12-31"))
                        .redemptionProceeds(Money.of(1_000))
                        .paidUpCapital(Money.of(100))
                        .build()))
                .estateFreeze(EstateFreezeEvent.builder()
                        .type(FreezeType.SECTION_86)
                        .date(LocalDate.parse("2027-01-01"))
                        .build())
                .windUp(WindUpEvent.builder()
                        .type(WindUpType.VOLUNTARY_DISSOLUTION)
                        .resolutionDate(LocalDate.parse("2025-12-31"))
                        .build())
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(nullListsAndAfterEnd))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactlyInAnyOrder(
                                        "dividends[0].payableDate",
                                        "redemptions[0].date",
                                        "estateFreeze.date",
                                        "windUp.resolutionDate"));

        var nullItems = new java.util.ArrayList<DividendEvent>();
        nullItems.add(null);
        nullItems.add(DividendEvent.builder()
                .type(DividendType.ELIGIBLE)
                .amount(Money.of(1))
                .build());
        var nullRedemptions = new java.util.ArrayList<RedemptionEvent>();
        nullRedemptions.add(null);
        nullRedemptions.add(RedemptionEvent.builder()
                .redemptionProceeds(Money.of(1))
                .paidUpCapital(Money.ZERO)
                .build());
        assertThatThrownBy(() -> NORMALIZER.normalize(ComplianceRequest.builder()
                        .province(Province.ON)
                        .taxYearStart(LocalDate.parse("2026-01-01"))
                        .taxYearEnd(LocalDate.parse("2026-12-31"))
                        .dividends(nullItems)
                        .redemptions(nullRedemptions)
                        .estateFreeze(EstateFreezeEvent.builder()
                                .type(FreezeType.SECTION_86)
                                .build())
                        .windUp(WindUpEvent.builder()
                                .type(WindUpType.VOLUNTARY_DISSOLUTION)
                                .build())
                        .build()))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> NORMALIZER.normalize(ComplianceRequest.builder()
                        .province(Province.ON)
                        .taxYearStart(LocalDate.parse("2026-01-01"))
                        .taxYearEnd(LocalDate.parse("2026-12-31"))
                        .dividends(null)
                        .redemptions(null)
                        .build()))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void rollsOntarioAndFederalHolidayDueDatesAndChecksTightenedObcaCitations() {
        // 2026-07-01 (Canada Day, federal holiday) -> T2054 rolls to 2026-07-02
        // 2026-06-16 + 15 days = 2026-07-01 (Canada Day, Ontario holiday) -> ISC update rolls to 2026-07-02
        // 2026-12-16 + 10 days = 2026-12-26 (Saturday; Ontario Legislation Act rolls to Monday 2026-12-28)
        var dissolutionRequest = ComplianceRequest.builder()
                .province(Province.ON)
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .dividends(List.of(DividendEvent.builder()
                        .type(DividendType.CAPITAL)
                        .payableDate(LocalDate.parse("2026-07-01"))
                        .amount(Money.of(10_000))
                        .build()))
                .redemptions(List.of(RedemptionEvent.builder()
                        .date(LocalDate.parse("2026-05-01"))
                        .redemptionProceeds(Money.of(5_000))
                        .paidUpCapital(Money.of(1_000))
                        .build()))
                .estateFreeze(EstateFreezeEvent.builder()
                        .type(FreezeType.SECTION_86)
                        .date(LocalDate.parse("2026-06-16"))
                        .build())
                .windUp(WindUpEvent.builder()
                        .type(WindUpType.VOLUNTARY_DISSOLUTION)
                        .resolutionDate(LocalDate.parse("2026-12-20"))
                        .build())
                .build();

        var response = CALCULATOR.evaluate(NORMALIZER.normalize(dissolutionRequest));

        assertThat(response.filings())
                .filteredOn(f -> f.type() == FilingType.T2054)
                .singleElement()
                .satisfies(f -> {
                    assertThat(f.due().dueDate()).isEqualTo(LocalDate.parse("2026-07-01"));
                    assertThat(f.due().paymentDate()).isEqualTo(LocalDate.parse("2026-07-02"));
                });
        assertThat(response.minuteBookEntries())
                .filteredOn(e -> e.type() == MinuteBookEntryType.SECURITIES_REGISTER_UPDATE
                        && e.event() == ComplianceResponse.EventType.REDEMPTION)
                .singleElement()
                .satisfies(e -> assertThat(e.section()).isEqualTo("141(1)"));
        assertThat(response.minuteBookEntries())
                .filteredOn(e -> e.type() == MinuteBookEntryType.ARTICLES_OF_AMENDMENT_SPECIAL_RESOLUTION)
                .singleElement()
                .satisfies(e -> assertThat(e.section()).isEqualTo("168(1), (5), 171(1)"));
        assertThat(response.minuteBookEntries())
                .filteredOn(e -> e.type() == MinuteBookEntryType.SHARE_CERTIFICATES_ISSUANCE)
                .singleElement()
                .satisfies(e -> assertThat(e.section()).isEqualTo("54(1), (3)"));
        assertThat(response.minuteBookEntries())
                .filteredOn(e -> e.type() == MinuteBookEntryType.VOLUNTARY_DISSOLUTION_AUTHORIZATION)
                .singleElement()
                .satisfies(e -> assertThat(e.section()).isEqualTo("237, 238"));
        assertThat(response.minuteBookEntries())
                .filteredOn(e -> e.type() == MinuteBookEntryType.ISC_REGISTER_UPDATE)
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.due().dueDate()).isEqualTo(LocalDate.parse("2026-07-01"));
                    assertThat(e.due().paymentDate()).isEqualTo(LocalDate.parse("2026-07-02"));
                });

        var windingUp = CALCULATOR.evaluate(NORMALIZER.normalize(dissolutionRequest.withWindUp(WindUpEvent.builder()
                .type(WindUpType.VOLUNTARY_WINDING_UP)
                .resolutionDate(LocalDate.parse("2026-12-16"))
                .build())));
        assertThat(windingUp.minuteBookEntries())
                .filteredOn(e -> e.type() == MinuteBookEntryType.VOLUNTARY_WINDING_UP_DIRECTOR_NOTICE)
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.due().dueDate()).isEqualTo(LocalDate.parse("2026-12-26"));
                    assertThat(e.due().paymentDate()).isEqualTo(LocalDate.parse("2026-12-28"));
                });
    }

    @Test
    @org.junit.jupiter.api.Tag("rules")
    void everyComplianceCitationExistsInStoredLaw() throws java.io.IOException {
        var base = ComplianceRequest.builder()
                .province(Province.ON)
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .specifiedForeignPropertyCost(Money.of(150_000))
                .hasShareholdersTenPercentOrMore(true)
                .hasRelatedOrAssociatedCorporations(true)
                .dividends(List.of(
                        DividendEvent.builder()
                                .type(DividendType.ELIGIBLE)
                                .payableDate(LocalDate.parse("2026-03-15"))
                                .amount(Money.of(10_000))
                                .build(),
                        DividendEvent.builder()
                                .type(DividendType.NON_ELIGIBLE)
                                .payableDate(LocalDate.parse("2026-12-15"))
                                .amount(Money.of(5_000))
                                .build(),
                        DividendEvent.builder()
                                .type(DividendType.CAPITAL)
                                .payableDate(LocalDate.parse("2026-06-01"))
                                .amount(Money.of(5_000))
                                .build()))
                .redemptions(List.of(RedemptionEvent.builder()
                        .date(LocalDate.parse("2026-07-01"))
                        .redemptionProceeds(Money.of(20_000))
                        .paidUpCapital(Money.of(1_000))
                        .build()))
                .estateFreeze(EstateFreezeEvent.builder()
                        .type(FreezeType.SECTION_85)
                        .date(LocalDate.parse("2026-08-01"))
                        .build())
                .build();

        var responses = List.of(
                CALCULATOR.evaluate(NORMALIZER.normalize(base.withWindUp(WindUpEvent.builder()
                        .type(WindUpType.VOLUNTARY_DISSOLUTION)
                        .resolutionDate(LocalDate.parse("2026-11-01"))
                        .discontinuanceDate(LocalDate.parse("2026-11-01"))
                        .build()))),
                CALCULATOR.evaluate(NORMALIZER.normalize(base.withWindUp(WindUpEvent.builder()
                        .type(WindUpType.VOLUNTARY_WINDING_UP)
                        .resolutionDate(LocalDate.parse("2026-11-01"))
                        .build()))));

        var citations = com.jagsits.financial.common.Json.mapper()
                .readTree(java.nio.file.Files.readString(java.nio.file.Path.of("src/test/resources/citations.json")));
        var acts = citations.path("acts");
        var lawDir = java.nio.file.Path.of("src/test/resources/law");
        var lawTexts = new java.util.HashMap<String, String>();
        var problems = new java.util.ArrayList<String>();
        var checked = 0;
        for (var response : responses) {
            var pairs = new java.util.ArrayList<java.util.Map.Entry<String, String>>();
            response.filings()
                    .forEach(f -> pairs.add(java.util.Map.entry(f.act().name(), f.section())));
            response.minuteBookEntries()
                    .forEach(m -> pairs.add(java.util.Map.entry(m.act().name(), m.section())));
            for (var pair : pairs) {
                checked++;
                var act = pair.getKey();
                var section = pair.getValue();
                var actNode = acts.path(act);
                if (actNode.isMissingNode()) {
                    problems.add(act + " " + section + ": act not in citations.json");
                    continue;
                }
                var text = lawTexts.computeIfAbsent(act, a -> {
                    var slug = actNode.path("law").asString("");
                    var pattern = java.util.regex.Pattern.quote(slug) + "-\\d{4}-\\d{2}-\\d{2}\\.(?:txt|xml)";
                    try (var files = java.nio.file.Files.list(lawDir)) {
                        var file = files.filter(p -> p.getFileName().toString().matches(pattern))
                                .sorted()
                                .findFirst()
                                .orElseThrow();
                        return com.jagsits.financial.common.LawText.normalized(
                                com.jagsits.financial.common.LawText.read(file));
                    } catch (java.io.IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                });
                String lastSec = "";
                for (var part : section.split(",\\s*", -1)) {
                    var trimmed = part.trim();
                    if (trimmed.isEmpty()) {
                        continue;
                    }
                    String secNum;
                    String sub;
                    if (trimmed.startsWith("(")) {
                        secNum = lastSec;
                        sub = trimmed;
                    } else {
                        int paren = trimmed.indexOf('(');
                        secNum = paren >= 0 ? trimmed.substring(0, paren) : trimmed;
                        sub = paren >= 0 ? trimmed.substring(paren) : "";
                        lastSec = secNum;
                    }
                    if (!secNum.isBlank()) {
                        var bounded = java.util.regex.Pattern.compile(
                                "(?<![0-9.])" + java.util.regex.Pattern.quote(secNum) + "(?![0-9.])");
                        if (!bounded.matcher(text).find()) {
                            problems.add(act + " " + section + ": section " + secNum + " not found in stored law");
                        }
                    }
                    if (!sub.isBlank()) {
                        var firstSub = sub.substring(0, sub.indexOf(')') + 1);
                        if (!text.contains(firstSub)) {
                            problems.add(act + " " + section + ": subsection " + firstSub + " not found in stored law");
                        }
                    }
                }
            }
        }
        assertThat(checked).as("compliance citations checked").isGreaterThan(20);
        assertThat(problems).as("invalid ComplianceResponse citations").isEmpty();
    }
}
