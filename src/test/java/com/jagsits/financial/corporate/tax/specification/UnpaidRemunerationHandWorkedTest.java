package com.jagsits.financial.corporate.tax.specification;

import static com.jagsits.financial.corporate.tax.specification.SpineHandWorkedTest.dollars;
import static com.jagsits.financial.corporate.tax.specification.SpineHandWorkedTest.lines;

import com.jagsits.financial.common.specification.corporate.CorporateTaxCase;
import com.jagsits.financial.common.specification.corporate.CorporateTaxModel;
import com.jagsits.financial.common.specification.corporate.Schedule1;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** ITA s. 78(4) on Schedule 1, worked by hand from the Act before the model ran. */
class UnpaidRemunerationHandWorkedTest implements WithAssertions {

    /**
     * The year ends December 31, 2026; its 180th day after is June 29, 2027. Of the salaries the books expensed and
     * owed at the year end, $10,000 paid that day isn't unpaid on it; $5,000 paid June 30 and $2,000 never paid are:
     * added back, $7,000 (line 296). $3,000 of 2025's paid June 30, 2026 (the 181st day after its end) is deducted
     * (line 396); $4,000 paid June 29, 2026 (the 180th) was deductible in 2025 and isn't. Net income 100,000 + 7,000 - 3,000 = 104,000.
     */
    @Test
    void addedBackWhenUnpaid180DaysAfterTheYearEnd() {
        var c = CorporateTaxCase.builder()
                .statements(CorporateTaxCase.Statements.builder()
                        .businessIncome(dollars(100_000))
                        .unpaidRemuneration(List.of(
                                unpaid(10_000, LocalDate.parse("2027-06-29")),
                                unpaid(5_000, LocalDate.parse("2027-06-30")),
                                unpaid(2_000, null)))
                        .earlierYearsRemunerationPaid(List.of(
                                earlier(3_000, LocalDate.parse("2026-06-30")),
                                earlier(4_000, LocalDate.parse("2026-06-29"))))
                        .build())
                .build();

        assertThat(CorporateTaxModel.lines(List.of(Schedule1.of(c))))
                .containsAllEntriesOf(lines(Map.ofEntries(
                        Map.entry("SCHEDULE_1.A", "100000"),
                        Map.entry("SCHEDULE_1.296", "7000"),
                        Map.entry("SCHEDULE_1.500", "7000"),
                        Map.entry("SCHEDULE_1.396", "3000"),
                        Map.entry("SCHEDULE_1.510", "3000"),
                        Map.entry("SCHEDULE_1.C", "104000"))));
    }

    private static CorporateTaxCase.EarlierYearRemuneration earlier(long amount, LocalDate paid) {
        return CorporateTaxCase.EarlierYearRemuneration.builder()
                .yearEnd(LocalDate.parse("2025-12-31"))
                .amount(dollars(amount))
                .paid(paid)
                .build();
    }

    private static CorporateTaxCase.UnpaidRemuneration unpaid(long amount, LocalDate paid) {
        return CorporateTaxCase.UnpaidRemuneration.builder()
                .amount(dollars(amount))
                .paid(paid)
                .build();
    }
}
