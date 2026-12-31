package com.jagsits.financial.personal.benefit.payment;

import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * One benefit's published payment dates by year: one in each month it's paid, the same months every year. A year after
 * them uses the latest year's day in the same month.
 */
public final class PaymentCalendar {

    private final Map<YearMonth, LocalDate> published = new HashMap<>();
    private final Map<Integer, Integer> latestDayByMonth = new HashMap<>();
    private final TablesUsed tables;

    public PaymentCalendar(String file, Map<String, List<LocalDate>> dates, TablesUsed tables) {
        this.tables = tables;
        var byYear = new TreeMap<Year, List<LocalDate>>();
        dates.forEach((year, days) -> byYear.put(Year.parse(year), days));
        byYear.forEach((year, days) -> {
            if (days.stream().anyMatch(d -> !Year.from(d).equals(year))
                    || days.stream().map(YearMonth::from).distinct().count() != days.size()) {
                throw new IllegalStateException(file + ": " + year + " needs one date in each month paid");
            }
            days.forEach(date -> published.put(YearMonth.from(date), date));
        });
        byYear.lastEntry().getValue().forEach(date -> latestDayByMonth.put(date.getMonthValue(), date.getDayOfMonth()));
    }

    public TablesUsed tablesUsed() {
        return tables;
    }

    public LocalDate paymentDate(YearMonth month) {
        var date = published.get(month);
        if (date != null) {
            return date;
        }
        var day = latestDayByMonth.get(month.getMonthValue());
        if (day == null) {
            throw new IllegalArgumentException("No payment in " + month.getMonth());
        }
        return month.atDay(Math.min(day, month.lengthOfMonth()));
    }

    @Value
    @Builder
    public static class Reference implements ReferenceFile {
        ReferenceTable.Status status;
        List<Source> sources;
        JsonNode notes;
        Map<String, List<LocalDate>> dates;
    }
}
