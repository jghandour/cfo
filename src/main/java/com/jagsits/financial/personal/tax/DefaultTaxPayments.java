package com.jagsits.financial.personal.tax;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Holidays;
import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TimeLimits;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.List;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import lombok.Value;
import tools.jackson.databind.JsonNode;

@RequiredArgsConstructor
final class DefaultTaxPayments implements TaxPayments {

    private final MonthDay balanceDue;
    private final int trustBalanceDueDays;
    private final MonthDay partXI01Due;
    private final int partXExcessTaxDueDays;
    private final Money instalmentThreshold;
    private final Money selfEmployedContributionsThreshold;
    private final List<MonthDay> instalmentDates;
    private final Holidays holidays;
    private final TablesUsed tables;

    private final Cache<Year, List<LocalDate>> dueDatesCache =
            Caffeine.newBuilder().maximumSize(256).build();

    private final Cache<Year, List<LocalDate>> datesCache =
            Caffeine.newBuilder().maximumSize(256).build();

    static DefaultTaxPayments of(Undated<Reference> read, TimeLimits timeLimits) {
        var reference = read.file();
        return new DefaultTaxPayments(
                monthDay(reference.getBalanceDue()),
                reference.getTrustBalanceDueDays(),
                monthDay(reference.getPartXI01Due()),
                reference.getPartXExcessTaxDueDays(),
                reference.getInstalments().getThreshold(),
                reference.getInstalments().getSelfEmployedContributionsThreshold(),
                reference.getInstalments().getDates().stream()
                        .map(DefaultTaxPayments::monthDay)
                        .toList(),
                timeLimits.holidays(Jurisdiction.FEDERAL),
                read.used().plus(timeLimits.tablesUsed(Jurisdiction.FEDERAL)));
    }

    private static MonthDay monthDay(String text) {
        return MonthDay.parse("--" + text);
    }

    @Override
    public TablesUsed tablesUsed() {
        return tables;
    }

    @Override
    public LocalDate balanceDueIn(Year year) {
        return balanceDue.atYear(year.getValue());
    }

    @Override
    public DueDay trustBalanceDueDay(Year taxationYear) {
        LocalDate day = taxationYear.atDay(taxationYear.length()).plusDays(trustBalanceDueDays);
        return DueDay.builder().dueDate(day).paymentDate(dueOn(day)).build();
    }

    @Override
    public DueDay partXI01DueDay(Year taxationYear) {
        LocalDate day = partXI01Due.atYear(taxationYear.plusYears(1).getValue());
        return DueDay.builder().dueDate(day).paymentDate(dueOn(day)).build();
    }

    @Override
    public DueDay partXExcessTaxDueDay(Year taxationYear) {
        LocalDate day = taxationYear.atDay(taxationYear.length()).plusDays(partXExcessTaxDueDays);
        return DueDay.builder().dueDate(day).paymentDate(dueOn(day)).build();
    }

    @Override
    public LocalDate dueOn(LocalDate day) {
        return holidays.dueOn(day);
    }

    @Override
    public Money instalmentThreshold() {
        return instalmentThreshold;
    }

    @Override
    public Money selfEmployedContributionsThreshold() {
        return selfEmployedContributionsThreshold;
    }

    @Override
    public List<LocalDate> instalmentDueDatesIn(Year year) {
        return dueDatesCache.get(
                year,
                y -> instalmentDates.stream().map(d -> d.atYear(y.getValue())).toList());
    }

    @Override
    public List<LocalDate> instalmentDatesIn(Year year) {
        return datesCache.get(
                year, y -> instalmentDueDatesIn(y).stream().map(this::dueOn).toList());
    }

    @SuppressWarnings("ClassCanBeRecord")
    @Value
    @Builder
    static class Reference implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        String balanceDue;
        int trustBalanceDueDays;
        String partXI01Due;
        int partXExcessTaxDueDays;
        Instalments instalments;
    }

    @SuppressWarnings("ClassCanBeRecord")
    @Value
    @Builder
    static class Instalments {
        Money threshold;
        Money selfEmployedContributionsThreshold;
        List<String> dates;
    }
}
