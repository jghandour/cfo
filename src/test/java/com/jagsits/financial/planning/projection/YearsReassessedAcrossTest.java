package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.corporate.tax.ReassessmentChange;
import com.jagsits.financial.planning.common.RoundChange;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The plan runs again while a run reassesses a return across year ends (a member of an associated group filed at its
 * year end on the agreement as the last run had it, reassessed on the calendar year's last close's, s. 125(3)), and
 * stops counting one whose reassessment turns: the years here are a run's as the corporate projector gives them, built
 * by hand to exercise {@link YearsReassessedAcross} directly.
 */
class YearsReassessedAcrossTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final Year Y2026 = Year.of(2026);
    private static final Year Y2027 = Year.of(2027);

    /** A run with no return reassessed (including every plan whose years all end December 31) changes nothing. */
    @Test
    void aRunWithNoneReassessedChangesNothing() {
        var across = new YearsReassessedAcross();

        assertThat(across.recap(List.of(year(Y2026, Map.of()), year(Y2027, Map.of()))))
                .isEqualTo(RoundChange.NONE);
        assertThat(YearsReassessedAcross.warnings(List.of(year(Y2026, Map.of())), 8))
                .isEmpty();
    }

    /**
     * HoldCo's 2026 reassessed $7,150 down in the first run: a change of $7,150 in 2026, so the plan runs again. The
     * next run files it on that agreement and reassesses nothing: no change, the runs end, and nothing is warned of.
     */
    @Test
    void aReassessmentIsAChangeUntilARunHasNone() {
        var across = new YearsReassessedAcross();

        var first = across.recap(List.of(year(Y2026, Map.of(HOLDCO, netTax(-7_150)))));
        var second = across.recap(List.of(year(Y2026, Map.of())));

        assertThat(first).isEqualTo(RoundChange.of(Y2026, Money.of(7_150)));
        assertThat(second).isEqualTo(RoundChange.NONE);
    }

    /**
     * A near tie that turns: HoldCo's 2026 reassessed $7,150 down in the first run, $7,150 up in the second (the
     * agreement flipped back on the first run's figures) and down again in the third. The first is a change; from the
     * second, its sign having changed, it no longer is, so the runs end with the second's reassessment booked. A
     * reassessment in the same direction in 2027 (down $1,000, then down $400) still counts each run.
     */
    @Test
    void aReassessmentThatChangesSignNoLongerCounts() {
        var across = new YearsReassessedAcross();

        var first = across.recap(
                List.of(year(Y2026, Map.of(HOLDCO, netTax(-7_150))), year(Y2027, Map.of(HOLDCO, netTax(-1_000)))));
        var second = across.recap(
                List.of(year(Y2026, Map.of(HOLDCO, netTax(7_150))), year(Y2027, Map.of(HOLDCO, netTax(-400)))));
        var third = across.recap(List.of(year(Y2026, Map.of(HOLDCO, netTax(-7_150)))));

        assertThat(first.largest()).isEqualTo(Money.of(7_150));
        assertThat(first.years()).containsExactly(Y2026, Y2027);
        assertThat(second).isEqualTo(RoundChange.of(Y2027, Money.of(400)));
        assertThat(third).isEqualTo(RoundChange.NONE);
    }

    /**
     * What the last run booked is warned of, CORPORATE_YEARS_NOT_SETTLED, by year and corporation, with its size: the
     * net tax's change, $7,150 either way; and where the tax is the same to the cent, the largest pool's, here a GRIP
     * moved $36,000 at the year's end.
     */
    @Test
    void theLastRunsReassessmentsAreWarnedOf() {
        var years = List.of(
                year(Y2026, Map.of(HOLDCO, netTax(-7_150))),
                year(
                        Y2027,
                        Map.of(
                                HOLDCO,
                                ReassessmentChange.NONE.toBuilder()
                                        .grip(Money.of(36_000))
                                        .build())));

        var warnings = YearsReassessedAcross.warnings(years, 8);

        assertThat(warnings)
                .extracting(Warning::year, Warning::code, Warning::amount)
                .containsExactly(
                        tuple(Y2026, "CORPORATE_YEARS_NOT_SETTLED", Money.of(7_150)),
                        tuple(Y2027, "CORPORATE_YEARS_NOT_SETTLED", Money.of(36_000)));
        assertThat(warnings).allSatisfy(w -> {
            assertThat(w.about()).containsExactly(HOLDCO);
            assertThat(Solver.CORPORATE_YEARS.warned(w)).isTrue();
            // Every amount is booked as the rules say: the reassessment owed, the next year opened on it.
            assertThat(Solver.leavesBooksApproximate(w)).isFalse();
        });
    }

    /**
     * A holder's Part IV reassessment across year ends (recorded on the calendar year its payer closed in, keyed by
     * the holder's own year) counts as a change until a run settles with none, stops counting once its sign flips, and
     * is warned of if still present on the last run.
     */
    @Test
    void holderReassessmentsAcrossYearEndsCountAndWarn() {
        var across = new YearsReassessedAcross();
        var holderUp = List.of(CorporationsYear.HolderReassessed.builder()
                .corporationId(HOLDCO)
                .taxYear(TaxYear.calendar(Y2026))
                .change(netTax(3_833))
                .build());
        var holderDown = List.of(CorporationsYear.HolderReassessed.builder()
                .corporationId(HOLDCO)
                .taxYear(TaxYear.calendar(Y2026))
                .change(netTax(-3_833))
                .build());

        var first = across.recap(List.of(year(Y2027, Map.of(), holderUp)));
        var second = across.recap(List.of(year(Y2027, Map.of(), holderDown)));
        var warnings = YearsReassessedAcross.warnings(List.of(year(Y2027, Map.of(), holderUp)), 8);

        assertThat(first).isEqualTo(RoundChange.of(Y2026, Money.of(3_833)));
        assertThat(second).isEqualTo(RoundChange.NONE);
        assertThat(warnings)
                .extracting(Warning::year, Warning::code, Warning::amount)
                .containsExactly(tuple(Y2026, "CORPORATE_YEARS_NOT_SETTLED", Money.of(3_833)));
    }

    /**
     * Multiple provisional holder reassessments for the same {@code (corporationId, taxYear)} within a single run
     * (e.g., two payers closing in the same year with opposite-signed deltas) are summed before checking sign flips and
     * emitting warnings, so a single run never falsely marks the key as turned or emits duplicate warnings.
     */
    @Test
    void multipleHolderReassessmentsForSameYearInOneRunAggregate() {
        var across = new YearsReassessedAcross();
        var twoPayers = List.of(
                CorporationsYear.HolderReassessed.builder()
                        .corporationId(HOLDCO)
                        .taxYear(TaxYear.calendar(Y2026))
                        .change(netTax(5_000))
                        .build(),
                CorporationsYear.HolderReassessed.builder()
                        .corporationId(HOLDCO)
                        .taxYear(TaxYear.calendar(Y2026))
                        .change(netTax(-2_000))
                        .build());

        var first = across.recap(List.of(year(Y2027, Map.of(), twoPayers)));
        var warnings = YearsReassessedAcross.warnings(List.of(year(Y2027, Map.of(), twoPayers)), 8);

        assertThat(first).isEqualTo(RoundChange.of(Y2026, Money.of(3_000)));
        assertThat(warnings)
                .extracting(Warning::year, Warning::code, Warning::amount)
                .containsExactly(tuple(Y2026, "CORPORATE_YEARS_NOT_SETTLED", Money.of(3_000)));
    }

    private static ReassessmentChange netTax(int dollars) {
        return ReassessmentChange.NONE.toBuilder().netTax(Money.of(dollars)).build();
    }

    /** A calendar year of a run with these returns reassessed across year ends and nothing else. */
    private static CorporationsYear year(Year year, Map<CorporationId, ReassessmentChange> reassessedAcross) {
        return year(year, reassessedAcross, List.of());
    }

    private static CorporationsYear year(
            Year year,
            Map<CorporationId, ReassessmentChange> reassessedAcross,
            List<CorporationsYear.HolderReassessed> holderReassessedAcross) {
        return CorporationsYear.builder()
                .year(year)
                .corporations(Map.of())
                .booked(Map.of())
                .warnings(List.of())
                .netTaxAsFiled(Money.ZERO)
                .capitalDividendsPastCda(Map.of())
                .notAtArmsLength(Map.of())
                .nextYearNotAtArmsLength(Map.of())
                .taxPayments(Map.of())
                .retyped(Map.of())
                .dividendsOnShares(Map.of())
                .beforeClosing(Map.of())
                .reassessedAcross(reassessedAcross)
                .holderReassessedAcross(holderReassessedAcross)
                .build();
    }
}
