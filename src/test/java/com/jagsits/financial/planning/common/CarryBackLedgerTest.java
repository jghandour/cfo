package com.jagsits.financial.planning.common;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.PersonId;
import java.time.LocalDate;
import java.time.Year;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class CarryBackLedgerTest implements WithAssertions {

    private static final Year LOSS_CALENDAR_YEAR = Year.of(2030);
    private static final TaxYear LOSS_YEAR = TaxYear.calendar(LOSS_CALENDAR_YEAR);
    private static final LocalDate LOSS_END = LOSS_YEAR.end();
    private static final PersonId ALEX = PersonId.of("alex");

    private static Map<Losses.Type, Map<TaxYear, Money>> to(
            Map<TaxYear, Money> capital, Map<TaxYear, Money> nonCapital) {
        var to = new EnumMap<Losses.Type, Map<TaxYear, Money>>(Losses.Type.class);
        to.put(Losses.Type.NET_CAPITAL, new TreeMap<>(capital));
        to.put(Losses.Type.NON_CAPITAL, new TreeMap<>(nonCapital));
        return to;
    }

    @Test
    void theFormsLinesAreTheYearsBeforeTheFirstFirst() {
        assertThat(CarryBackLedger.previousYears(LOSS_CALENDAR_YEAR))
                .containsExactly(Year.of(2029), Year.of(2028), Year.of(2027));
        var byYear = CarryBackLedger.byCalendarTaxYear(
                LOSS_CALENDAR_YEAR, List.of(Money.of(100), Money.ZERO, Money.of(300)));
        assertThat(byYear)
                .containsExactly(
                        Map.entry(TaxYear.calendar(Year.of(2027)), Money.of(300)),
                        Map.entry(TaxYear.calendar(Year.of(2029)), Money.of(100)));
        assertThat(CarryBackLedger.calendarLines(LOSS_CALENDAR_YEAR, byYear))
                .containsExactly(Money.of(100), Money.ZERO, Money.of(300));
    }

    /** A carry is kept by reference: what's left of a kind replaces it there, and the carry's holder sees it. */
    @Test
    void leaveReplacesAKindInTheCarryKept() {
        var ledger = new CarryBackLedger<PersonId, TaxYear>(TaxYear::end);
        var y2028 = TaxYear.calendar(Year.of(2028));
        var to = to(Map.of(), Map.of(y2028, Money.of(500)));
        ledger.carried(LOSS_YEAR, ALEX, to);
        assertThat(ledger.carriedAny(LOSS_YEAR, ALEX)).isTrue();

        ledger.leave(LOSS_YEAR, ALEX, Losses.Type.NON_CAPITAL, Map.of(y2028, Money.ZERO));
        assertThat(to.get(Losses.Type.NON_CAPITAL)).containsExactly(Map.entry(y2028, Money.ZERO));
        assertThat(ledger.carriedAny(LOSS_YEAR, ALEX)).isFalse();
        assertThat(ledger.lossCarryBack(LOSS_YEAR, ALEX, Money.ZERO).nonCapitalLosses())
                .isEmpty();
    }

    @Test
    void aTakeBackIsANegativeCarryIn() {
        var ledger = new CarryBackLedger<PersonId, TaxYear>(TaxYear::end);
        var earlier = TaxYear.calendar(Year.of(2028));
        ledger.carryIn(earlier, ALEX, CarriedBack.of(LOSS_END, Losses.Type.NON_CAPITAL.losses(Money.of(500))));
        ledger.takeBack(LOSS_YEAR, ALEX, Losses.Type.NON_CAPITAL, earlier, Money.of(200));
        assertThat(ledger.carriedIn(earlier, ALEX).nonCapital()).containsExactly(Map.entry(LOSS_END, Money.of(300)));
        assertThat(ledger.carriedIn(TaxYear.calendar(Year.of(2027)), ALEX)).isEqualTo(CarriedBack.NONE);
    }

    @Test
    void refundsCommittedAndRepaid() {
        var ledger = new CarryBackLedger<PersonId, TaxYear>(TaxYear::end);
        ledger.commitRefunds(LOSS_YEAR, Map.of(ALEX, Money.of(120)));
        ledger.repay(LOSS_YEAR, ALEX, Money.of(20));
        ledger.repay(LOSS_YEAR, ALEX, Money.of(30));
        assertThat(ledger.committedRefunds(LOSS_YEAR)).containsExactly(Map.entry(ALEX, Money.of(120)));
        assertThat(ledger.refundRepaid(LOSS_YEAR, ALEX)).isEqualTo(Money.of(50));
        assertThat(ledger.refundRepaid(TaxYear.calendar(LOSS_CALENDAR_YEAR.plusYears(1)), ALEX))
                .isEqualTo(Money.ZERO);
    }

    /** A restore puts back what was carried in, as copied: a later carry in doesn't reach the copy. */
    @Test
    void restoreCarriedInGoesBackToTheCopy() {
        var ledger = new CarryBackLedger<PersonId, TaxYear>(TaxYear::end);
        var earlier = TaxYear.calendar(Year.of(2028));
        var y2027 = TaxYear.calendar(Year.of(2027));
        ledger.carryIn(earlier, ALEX, CarriedBack.of(LOSS_END, Losses.Type.NON_CAPITAL.losses(Money.of(500))));
        var kept = ledger.carriedInCopy();

        ledger.carryIn(earlier, ALEX, CarriedBack.of(LOSS_END, Losses.Type.NON_CAPITAL.losses(Money.of(100))));
        ledger.carryIn(y2027, ALEX, CarriedBack.of(LOSS_END, Losses.Type.NON_CAPITAL.losses(Money.of(50))));
        assertThat(kept.get(earlier).get(ALEX).nonCapital()).containsExactly(Map.entry(LOSS_END, Money.of(500)));
        ledger.restoreCarriedIn(kept);

        assertThat(ledger.carriedIn(earlier, ALEX).nonCapital()).containsExactly(Map.entry(LOSS_END, Money.of(500)));
        assertThat(ledger.carriedIn(y2027)).isEmpty();
    }
}
