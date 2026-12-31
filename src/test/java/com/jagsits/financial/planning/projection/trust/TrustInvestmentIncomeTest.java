package com.jagsits.financial.planning.projection.trust;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.personal.attribution.PropertyIncome;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class TrustInvestmentIncomeTest implements WithAssertions {

    private static final TrustId TRUST = TrustId.of("family-trust");
    private static final PersonId ALEX = PersonId.of("p1");
    private static final PersonId SAM = PersonId.of("p2");

    @Test
    void figuresStillMovingAreWarnedInTheFirstYearTheyDifferByAllTheyDiffer() {
        var ranWith = income(Map.of(Year.of(2026), of(5_000, 4_000), Year.of(2027), of(5_000, 4_000)));
        var last = income(Map.of(Year.of(2026), of(5_000, 4_000), Year.of(2027), of(5_010, 3_995)));

        var warnings = last.unsettled(ranWith, List.of());

        assertThat(last.same(ranWith)).isFalse();
        assertThat(warnings).singleElement().satisfies(w -> {
            assertThat(w.code()).isEqualTo("TRUST_PAYOUTS_UNSETTLED");
            assertThat(w.year()).isEqualTo(Year.of(2027));
            assertThat(w.amount()).isEqualByComparingTo(Money.of(15));
        });
    }

    @Test
    void settledFiguresAreNotWarned() {
        var figures = income(Map.of(Year.of(2026), of(5_000, 4_000)));

        assertThat(figures.same(figures)).isTrue();
        assertThat(figures.unsettled(figures, List.of())).isEmpty();
    }

    private static TrustInvestmentIncome income(Map<Year, TrustInvestmentIncome.ByTransferor> years) {
        return TrustInvestmentIncome.builder()
                .years(Map.of(TRUST, years))
                .incomeParts(Map.of())
                .build();
    }

    private static TrustInvestmentIncome.ByTransferor of(long fromProperty, long sams) {
        return TrustInvestmentIncome.ByTransferor.builder()
                .transferors(Map.of(
                        ALEX,
                        TrustInvestmentIncome.Of.builder()
                                .fromProperty(PropertyIncome.builder()
                                        .interestAndInvestmentIncome(Money.of(fromProperty))
                                        .build())
                                .included(Map.of(SAM, Money.of(sams)))
                                .eligibleDividendsReceived(List.of())
                                .nonEligibleDividendsReceived(List.of())
                                .build()))
                .build();
    }
}
