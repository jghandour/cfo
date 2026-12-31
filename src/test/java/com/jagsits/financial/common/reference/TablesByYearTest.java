package com.jagsits.financial.common.reference;

import com.jagsits.financial.common.Federal;
import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.Province;
import java.time.Year;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class TablesByYearTest implements WithAssertions {

    /**
     * The cache's stale-key guard: kept by the year alone (what a calculator's tables depend on), so each year, after
     * the others filled it, has its own tables and each strategy's for it.
     */
    @Test
    void aYearHasItsOwnTables() {
        var byYear = new TablesByYear();
        var withStrategies = new TablesByYear();
        var years = List.of(Year.of(2026), Year.of(2027), Year.of(2040));
        for (int round = 0; round < 2; round++) {
            for (var year : years) {
                assertThat(byYear.get(year, TablesByYearTest::federal).read())
                        .containsExactly(table(ReferenceTable.Type.PERSONAL_TAX, Federal.FEDERAL, year));
                assertThat(withStrategies
                                .get(
                                        year,
                                        TablesByYearTest::federal,
                                        List.of(ReferenceTable.Type.PAYROLL_TAX, ReferenceTable.Type.HST),
                                        (type, y) -> TablesUsed.of(List.of(table(type, Province.ON, y))))
                                .read())
                        .containsExactlyInAnyOrder(
                                table(ReferenceTable.Type.PERSONAL_TAX, Federal.FEDERAL, year),
                                table(ReferenceTable.Type.PAYROLL_TAX, Province.ON, year),
                                table(ReferenceTable.Type.HST, Province.ON, year));
            }
        }
    }

    @Test
    void aProvincesYearHasItsOwnTables() {
        var byProvince = new TablesByProvince();
        var years = List.of(Year.of(2026), Year.of(2027), Year.of(2040));
        for (int round = 0; round < 2; round++) {
            for (var province : Province.values()) {
                for (var year : years) {
                    assertThat(byProvince
                                    .get(
                                            province,
                                            year,
                                            y -> TablesUsed.of(
                                                    List.of(table(ReferenceTable.Type.PERSONAL_TAX, province, y))))
                                    .read())
                            .containsExactly(table(ReferenceTable.Type.PERSONAL_TAX, province, year));
                }
            }
        }
    }

    private static TablesUsed federal(Year year) {
        return TablesUsed.of(List.of(table(ReferenceTable.Type.PERSONAL_TAX, Federal.FEDERAL, year)));
    }

    private static PublishedTable table(ReferenceTable.Type type, Jurisdiction jurisdiction, Year year) {
        return PublishedTable.builder()
                .type(type)
                .jurisdiction(jurisdiction)
                .year(year)
                .status(ReferenceTable.Status.VERIFIED)
                .estimatedFor(Set.of())
                .build();
    }
}
