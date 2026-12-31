package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.funding.DividendCapacity;
import com.jagsits.financial.planning.household.funding.CorporateSource;
import com.jagsits.financial.planning.household.funding.TosiFree;
import java.time.LocalDate;
import java.time.Year;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class MidYearTosiFundingTest implements WithAssertions {

    private static final PersonId SAM = PersonId.of("p2");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final LocalDate BEFORE = LocalDate.parse("2026-03-01");
    private static final LocalDate CHANGE_END = LocalDate.parse("2026-06-30");
    private static final LocalDate AFTER = LocalDate.parse("2026-09-01");

    @Test
    void tosiFreeHasPartsInDetectsMidYearChanges() {
        var constant = TosiFree.builder().from(Map.of(SAM, Year.of(2026))).build();
        assertThat(constant.hasPartsIn(Year.of(2026))).isFalse();

        var midYear = TosiFree.builder()
                .from(Map.of(SAM, Year.of(2026)))
                .parts(Map.of(CHANGE_END, Set.of()))
                .build();
        assertThat(midYear.hasPartsIn(Year.of(2026))).isTrue();
        assertThat(midYear.hasPartsIn(Year.of(2027))).isFalse();
    }

    @Test
    void dividendSourceCanFillTestsReceiptDate() {
        var midYear = TosiFree.builder()
                .from(Map.of(SAM, Year.of(2026)))
                .parts(Map.of(CHANGE_END, Set.of()))
                .build();
        var corp = CorporateSource.builder()
                .corporationId(OPCO)
                .recipientIds(List.of(SAM))
                .tosiFree(midYear)
                .build();
        var source = new DividendSource(corp, null, null, null, null);

        assertThat(source.canFill(SAM, BEFORE)).isFalse();
        assertThat(source.canFill(SAM, CHANGE_END)).isFalse();
        assertThat(source.canFill(SAM, AFTER)).isTrue();
    }

    @Test
    void splitByDateCountsOnlyNonTosiFreeDaysAsSplitIncome() {
        var midYear = TosiFree.builder()
                .from(Map.of(SAM, Year.of(2026)))
                .parts(Map.of(CHANGE_END, Set.of()))
                .build();
        var typed = TypedDividends.empty();
        typed.to(SAM, BEFORE, Dividends.of(DividendType.NON_ELIGIBLE, Money.of(1_000)));
        typed.to(SAM, AFTER, Dividends.of(DividendType.NON_ELIGIBLE, Money.of(2_000)));

        var onSplitDays = new LinkedHashMap<PersonId, Dividends>();
        var hasFreeDay = new HashSet<PersonId>();
        var hasSplitDay = new HashSet<PersonId>();
        TypedDividends.splitByDate(typed, midYear, DividendCapacity.NONE, onSplitDays, hasFreeDay, hasSplitDay);

        assertThat(hasSplitDay).containsExactly(SAM);
        assertThat(hasFreeDay).containsExactly(SAM);
        assertThat(onSplitDays).containsEntry(SAM, Dividends.of(DividendType.NON_ELIGIBLE, Money.of(1_000)));
    }
}
