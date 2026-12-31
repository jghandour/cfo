package com.jagsits.financial.accounting.compliance;

import com.jagsits.financial.accounting.compliance.ComplianceRequest.FreezeType;
import com.jagsits.financial.accounting.compliance.ComplianceResponse.EventType;
import com.jagsits.financial.accounting.compliance.ComplianceResponse.FilingRequirement;
import com.jagsits.financial.accounting.compliance.ComplianceResponse.FilingType;
import com.jagsits.financial.accounting.compliance.ComplianceResponse.MinuteBookEntry;
import com.jagsits.financial.accounting.compliance.ComplianceResponse.MinuteBookEntryType;
import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultComplianceCalculator implements ComplianceCalculator {

    private final ByProvince<ProvincialCompliance> provinces;
    private final Undated<ComplianceTables> tables;
    private final TimeLimits timeLimits;
    private final String engineVersion;

    @Override
    public ComplianceResponse evaluate(ComplianceRequest request) {
        var filingRules = tables.file().getFiling();
        var taxYear = TaxYear.builder()
                .start(request.getTaxYearStart())
                .end(request.getTaxYearEnd())
                .build();
        DueDay t2Due =
                timeLimits.dueDay(taxYear.monthsAfterEnd(filingRules.getMonthsAfterYearEnd()), Jurisdiction.FEDERAL);

        var filings = new ArrayList<FilingRequirement>();
        var minuteBook = new ArrayList<MinuteBookEntry>();

        // 1. T2 return and schedules (ITA s. 150(1)(a))
        filings.add(FilingRequirement.builder()
                .type(FilingType.T2_RETURN)
                .form(Form.T2)
                .act(Act.INCOME_TAX_ACT)
                .section("150(1)(a)")
                .due(t2Due)
                .build());
        if (request.isHasShareholdersTenPercentOrMore()) {
            filings.add(FilingRequirement.builder()
                    .type(FilingType.T2_SCHEDULE_50)
                    .form(Form.T2_SCHEDULE_50)
                    .act(Act.INCOME_TAX_ACT)
                    .section("150(1)(a)")
                    .due(t2Due)
                    .build());
        }
        if (request.isHasRelatedOrAssociatedCorporations()) {
            filings.add(FilingRequirement.builder()
                    .type(FilingType.T2_SCHEDULE_9)
                    .form(Form.T2_SCHEDULE_9)
                    .act(Act.INCOME_TAX_ACT)
                    .section("150(1)(a)")
                    .due(t2Due)
                    .build());
        }

        // 2. T1135 — Foreign Income Verification Statement (ITA s. 233.3(1), (3))
        if (request.getSpecifiedForeignPropertyCost().isGreaterThan(filingRules.getT1135Threshold())) {
            filings.add(FilingRequirement.builder()
                    .type(FilingType.T1135)
                    .form(Form.T1135)
                    .act(Act.INCOME_TAX_ACT)
                    .section("233.3(1), (3)")
                    .due(t2Due)
                    .build());
        }

        // 3. Dividends (T5, T2054, s. 89(14)) and redemptions (s. 84(3) deemed dividends -> T5)
        LocalDate discontinuance = request.findWindUp()
                .flatMap(ComplianceRequest.WindUpEvent::findDiscontinuanceDate)
                .orElse(null);
        var preDiscontinuanceT5Years = new TreeSet<Year>();
        var postDiscontinuanceT5Years = new TreeSet<Year>();

        for (var dividend : request.getDividends()) {
            LocalDate paidDate = dividend.effectivePaidDate();
            if (dividend.getType() == DividendType.CAPITAL) {
                LocalDate earlier = dividend.getPayableDate().isBefore(paidDate) ? dividend.getPayableDate() : paidDate;
                DueDay t2054Due = timeLimits.dueDay(earlier, Jurisdiction.FEDERAL);
                filings.add(FilingRequirement.builder()
                        .type(FilingType.T2054)
                        .form(Form.T2054)
                        .act(Act.INCOME_TAX_ACT)
                        .section("83(2)")
                        .due(t2054Due)
                        .eventDate(earlier)
                        .build());
                // ITR s. 2101(b)/(c) certified resolution or authorization, (d) CDA computation schedule
                // (and (e) where a late s. 83(3) election applies).
                minuteBook.add(MinuteBookEntry.builder()
                        .type(MinuteBookEntryType.CAPITAL_DIVIDEND_ELECTION)
                        .event(EventType.DIVIDEND)
                        .act(Act.INCOME_TAX_REGULATIONS)
                        .section("2101(b), (c), (d)")
                        .eventDate(earlier)
                        .due(t2054Due)
                        .build());
            } else {
                recordT5Payment(paidDate, discontinuance, preDiscontinuanceT5Years, postDiscontinuanceT5Years);
                if (dividend.getType() == DividendType.ELIGIBLE) {
                    DueDay atPayment = DueDay.builder()
                            .dueDate(paidDate)
                            .paymentDate(paidDate)
                            .build();
                    minuteBook.add(MinuteBookEntry.builder()
                            .type(MinuteBookEntryType.ELIGIBLE_DIVIDEND_DESIGNATION)
                            .event(EventType.DIVIDEND)
                            .act(Act.INCOME_TAX_ACT)
                            .section("89(14)")
                            .eventDate(paidDate)
                            .due(atPayment)
                            .build());
                }
            }
        }

        for (var redemption : request.getRedemptions()) {
            if (redemption.hasDeemedDividend()) {
                recordT5Payment(
                        redemption.getDate(), discontinuance, preDiscontinuanceT5Years, postDiscontinuanceT5Years);
            }
        }

        // Pre-discontinuance payments may be accelerated by ITR s. 205(2) (30 days after discontinuance)
        for (Year calendarYear : preDiscontinuanceT5Years) {
            LocalDate standardDue =
                    calendarYear.plusYears(1).atMonth(Month.FEBRUARY).atEndOfMonth();
            LocalDate rawDue = standardDue;
            String section = "201(1)(a), 205(1)";
            if (discontinuance != null) {
                LocalDate discontinuanceDue = discontinuance.plusDays(filingRules.getT5DiscontinuanceDays());
                if (discontinuanceDue.isBefore(standardDue)) {
                    rawDue = discontinuanceDue;
                    section = "201(1)(a), 205(2)";
                }
            }
            filings.add(FilingRequirement.builder()
                    .type(FilingType.T5_SLIPS_AND_SUMMARY)
                    .form(Form.T5_SUMMARY)
                    .act(Act.INCOME_TAX_REGULATIONS)
                    .section(section)
                    .due(timeLimits.dueDay(rawDue, Jurisdiction.FEDERAL))
                    .calendarYear(calendarYear)
                    .build());
        }
        // Payments made strictly after discontinuance keep the standard ITR s. 205(1) Feb 28/29 deadline
        for (Year calendarYear : postDiscontinuanceT5Years) {
            LocalDate standardDue =
                    calendarYear.plusYears(1).atMonth(Month.FEBRUARY).atEndOfMonth();
            filings.add(FilingRequirement.builder()
                    .type(FilingType.T5_SLIPS_AND_SUMMARY)
                    .form(Form.T5_SUMMARY)
                    .act(Act.INCOME_TAX_REGULATIONS)
                    .section("201(1)(a), 205(1)")
                    .due(timeLimits.dueDay(standardDue, Jurisdiction.FEDERAL))
                    .calendarYear(calendarYear)
                    .build());
        }

        // 4. Estate freeze (s. 85 rollover triggers T2057)
        request.findEstateFreeze().ifPresent(freeze -> {
            if (freeze.getType() == FreezeType.SECTION_85) {
                LocalDate individualDue = filingRules
                        .getIndividualFilingDue()
                        .atYear(freeze.getDate().getYear() + 1);
                LocalDate fallbackEarliest = individualDue.isBefore(t2Due.dueDate()) ? individualDue : t2Due.dueDate();
                LocalDate rawDue = freeze.findEarliestPartyFilingDueDate().orElse(fallbackEarliest);
                filings.add(FilingRequirement.builder()
                        .type(FilingType.T2057)
                        .form(Form.T2057)
                        .act(Act.INCOME_TAX_ACT)
                        .section("85(1), (6)")
                        .due(timeLimits.dueDay(rawDue, Jurisdiction.FEDERAL))
                        .eventDate(freeze.getDate())
                        .build());
            }
        });

        // 5. Provincial corporate-law minute-book entries
        var provincial = provinces.get(request.getProvince());
        minuteBook.addAll(provincial.minuteBookEntries(request, timeLimits));

        TablesUsed used =
                tables.used().plus(timeLimits.tablesUsed(Jurisdiction.FEDERAL)).plus(provincial.tablesUsed(timeLimits));
        return ComplianceResponse.builder()
                .engine(Engine.of(engineVersion, used))
                .warnings(List.of())
                .filings(filings)
                .minuteBookEntries(minuteBook)
                .build();
    }

    private static void recordT5Payment(
            LocalDate paymentDate,
            @org.jspecify.annotations.Nullable LocalDate discontinuance,
            Set<Year> preDiscontinuance,
            Set<Year> postDiscontinuance) {
        Year year = Year.from(paymentDate);
        if (discontinuance != null && paymentDate.isAfter(discontinuance)) {
            postDiscontinuance.add(year);
        } else {
            preDiscontinuance.add(year);
        }
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        TablesUsed used = tables.used().plus(timeLimits.tablesUsed(Jurisdiction.FEDERAL));
        for (var provincial : provinces.all()) {
            used = used.plus(provincial.tablesUsed(timeLimits));
        }
        return used;
    }
}
