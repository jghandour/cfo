package com.jagsits.financial.planning.household.projector;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.funding.DividendCapacity;
import com.jagsits.financial.planning.household.funding.CorporateFunding;
import com.jagsits.financial.planning.household.funding.CorporateSource;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A taxation year the household draws on in two of its own years (HoldCo's, ending June 30: July to December of one,
 * January to June of the next): the second year's books go on from what the first drew on it (EarlierDraws), its
 * pools' use, its tiers and its cash. Driven below the request, which takes no year end but December 31 yet.
 */
class EarlierDrawsTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final MonthDay JUNE_30 = MonthDay.parse("--06-30");
    private static final LocalDate OCTOBER_1 = LocalDate.parse("2026-10-01");
    private static final LocalDate FEBRUARY_1 = LocalDate.parse("2027-02-01");
    private static final LocalDate LAST_DAY_OF_2026 = LocalDate.parse("2026-12-31");
    /** HoldCo's year from July 1, 2026 to June 30, 2027, which holds both draws. */
    private static final TaxYear ENDING_JUNE_2027 = TaxYear.endingIn(Year.of(2027), JUNE_30);

    /**
     * HoldCo's GRIP gives each of its taxation years $100,000 of eligible dividends. The household draws $60,000 on
     * October 1, 2026, all eligible, and $70,000 on February 1, 2027, of the same taxation year: its eligible part is
     * the GRIP left after October's, $100,000 - $60,000 = $40,000, the other $30,000 non-eligible (typed from none
     * used, it would be all eligible: $130,000 designated out of a $100,000 GRIP, an excessive designation, s. 89(1)).
     * July 15, 2027 is of the next taxation year, whose own GRIP types it: $70,000, all eligible. 2026's books keep
     * their own use: a further $50,000 tried on them on December 1, 2026 has $40,000 eligible left, whatever 2027
     * typed.
     */
    @Test
    void aSecondDrawOfTheTaxationYearInTheNextHouseholdYearIsTypedAfterTheFirst() {
        var funding = holdCo(Money.of(1_000_000), Money.of(100_000));
        var typing2026 = new DividendTyping(funding, EarlierDraws.NONE);

        assertThat(typing2026.typeOthers(HOLDCO, OCTOBER_1, Money.of(60_000)))
                .isEqualTo(Dividends.of(DividendType.ELIGIBLE, Money.of(60_000)));

        var earlier = typing2026.openPast(LAST_DAY_OF_2026, booked(Money.of(60_000), List.of()));
        assertThat(earlier.dividends()).containsOnlyKeys(HOLDCO);
        assertThat(earlier.dividends().get(HOLDCO).taxYear()).isEqualTo(ENDING_JUNE_2027);
        assertThat(earlier.dividends().get(HOLDCO).declared()).isEqualTo(Money.of(60_000));

        var typing2027 = new DividendTyping(funding, earlier);
        assertThat(typing2027.typeOthers(HOLDCO, FEBRUARY_1, Money.of(70_000)))
                .isEqualTo(Dividends.of(DividendType.ELIGIBLE, Money.of(40_000))
                        .plus(Dividends.of(DividendType.NON_ELIGIBLE, Money.of(30_000))));
        assertThat(typing2027.typeOthers(HOLDCO, LocalDate.parse("2027-07-15"), Money.of(70_000)))
                .isEqualTo(Dividends.of(DividendType.ELIGIBLE, Money.of(70_000)));
        assertThat(typing2026
                        .trialUse(HOLDCO, LocalDate.parse("2026-12-01"))
                        .type(
                                LocalDate.parse("2026-12-01"),
                                Money.of(50_000),
                                funding.capacity(HOLDCO, OCTOBER_1).tranches()))
                .isEqualTo(Dividends.of(DividendType.ELIGIBLE, Money.of(40_000))
                        .plus(Dividends.of(DividendType.NON_ELIGIBLE, Money.of(10_000))));
    }

    /**
     * A year whose taxation years all ended by its last day hands the next nothing: OpCo's calendar year 2026, drawn on
     * in October, isn't open past December 31, 2026.
     */
    @Test
    void aTaxationYearEndedByTheHouseholdsLastDayIsNotCarried() {
        var opco = CorporationId.of("opco");
        var funding = new CorporateFunding() {
            @Override
            public TaxYear taxYearOf(CorporationId corporationId, LocalDate day) {
                return TaxYear.calendar(Year.from(day));
            }

            @Override
            public DividendCapacity capacity(CorporationId corporationId, LocalDate day) {
                return DividendCapacity.NONE;
            }
        };
        var typing = new DividendTyping(funding, EarlierDraws.NONE);
        typing.typeOthers(opco, OCTOBER_1, Money.of(60_000));

        var booked = mock(BookedFlows.class);
        when(booked.capitalReturned()).thenReturn(List.of());
        assertThat(typing.openPast(LAST_DAY_OF_2026, booked).isEmpty()).isTrue();
    }

    /**
     * What HoldCo can still pay in cash in its year ending June 30, 2027, asked in the household's 2027: the year's
     * capacity as the funding gives it, $80,000 (LockstepFundingTest: $100,000 at its June 30, 2026 close less the
     * $20,000 dividend declared in the year), less what the household's 2026 drew on that year, September's $30,000
     * dividend and $5,000 of capital returned on November 1, 2026: $80,000 - $30,000 - $5,000 = $45,000 on February 1,
     * 2027, before 2027 draws anything. The capital returned on March 1, 2026, $7,000, was of the taxation year before
     * (ended June 30, 2026) and takes nothing off. July 15, 2027 is of the next taxation year, begun in 2027: nothing
     * of 2026's is taken off its $80,000.
     */
    @Test
    void whatATaxationYearCanStillPayIsLessWhatTheYearBeforeDrewOnIt() {
        var funding = holdCo(Money.of(80_000), Money.ZERO);
        var september1 = LocalDate.parse("2026-09-01");
        var typing2026 = new DividendTyping(funding, EarlierDraws.NONE);
        typing2026.typeOthers(HOLDCO, september1, Money.of(30_000));
        var earlier = typing2026.openPast(
                LAST_DAY_OF_2026,
                booked(
                        Money.of(30_000),
                        List.of(
                                capitalReturned(LocalDate.parse("2026-03-01"), Money.of(7_000)),
                                capitalReturned(LocalDate.parse("2026-11-01"), Money.of(5_000)))));

        var booked2027 = mock(BookedFlows.class);
        when(booked2027.dividendsPaidTotal(HOLDCO)).thenReturn(Money.ZERO);
        when(booked2027.capitalReturnedTotal(HOLDCO)).thenReturn(Money.ZERO);
        var july1 = LocalDate.parse("2027-07-01");
        when(booked2027.dividendsPaidFrom(HOLDCO, july1)).thenReturn(Money.ZERO);
        when(booked2027.capitalReturnedFrom(HOLDCO, july1)).thenReturn(Money.ZERO);
        var tiers = new FundingTiers(
                Year.of(2027),
                funding,
                mock(Timeline.class),
                mock(LifeEvents.class),
                _ -> Money.ZERO,
                _ -> Optional.empty(),
                booked2027,
                new DividendTyping(funding, earlier),
                mock(TrustPayoutBook.class),
                earlier,
                Set.of(),
                _ -> AccountId.of("cash"));
        var source = CorporateSource.builder().corporationId(HOLDCO).runs(1).build();

        assertThat(tiers.remaining(source, FEBRUARY_1)).isEqualTo(Money.of(45_000));
        assertThat(tiers.remaining(source, LocalDate.parse("2027-07-15"))).isEqualTo(Money.of(80_000));
    }

    /**
     * What a run of HoldCo's entries can still pay in its year ending June 30, 2027, asked in the household's 2027: its
     * tranches through the run, the $100,000 of GRIP, less what the corporation declared in that year, which the
     * household's 2026 paid $30,000 of on September 1 (all eligible): $100,000 - $30,000 = $70,000 on February 1, 2027.
     * The $5,000 of capital returned on November 1, 2026 is no dividend and takes nothing off the tranches (taken off,
     * it would be $65,000); it is off the cash the year can still pay, $200,000 - $30,000 - $5,000 = $165,000, which
     * doesn't bind. July 15, 2027, of the next taxation year, has its own $100,000.
     */
    @Test
    void whatARunCanStillPayIsLessWhatTheYearBeforeDeclaredAndNotItsCapitalReturned() {
        var funding = holdCo(Money.of(200_000), Money.of(100_000));
        var typing2026 = new DividendTyping(funding, EarlierDraws.NONE);
        typing2026.typeOthers(HOLDCO, LocalDate.parse("2026-09-01"), Money.of(30_000));
        var earlier = typing2026.openPast(
                LAST_DAY_OF_2026,
                booked(Money.of(30_000), List.of(capitalReturned(LocalDate.parse("2026-11-01"), Money.of(5_000)))));

        var booked2027 = mock(BookedFlows.class);
        when(booked2027.dividendsPaidTotal(HOLDCO)).thenReturn(Money.ZERO);
        when(booked2027.capitalReturnedTotal(HOLDCO)).thenReturn(Money.ZERO);
        var july1 = LocalDate.parse("2027-07-01");
        when(booked2027.dividendsPaidFrom(HOLDCO, july1)).thenReturn(Money.ZERO);
        when(booked2027.capitalReturnedFrom(HOLDCO, july1)).thenReturn(Money.ZERO);
        var tiers = new FundingTiers(
                Year.of(2027),
                funding,
                mock(Timeline.class),
                mock(LifeEvents.class),
                _ -> Money.ZERO,
                _ -> Optional.empty(),
                booked2027,
                new DividendTyping(funding, earlier),
                mock(TrustPayoutBook.class),
                earlier,
                Set.of(),
                _ -> AccountId.of("cash"));
        var source = CorporateSource.builder().corporationId(HOLDCO).runs(1).build();

        assertThat(tiers.runRoom(source, 0, FEBRUARY_1)).isEqualTo(Money.of(70_000));
        assertThat(tiers.remaining(source, FEBRUARY_1)).isEqualTo(Money.of(165_000));
        assertThat(tiers.runRoom(source, 0, LocalDate.parse("2027-07-15"))).isEqualTo(Money.of(100_000));
    }

    /** HoldCo, its years ending June 30, each with the same most to pay and the same GRIP for eligible dividends. */
    private static CorporateFunding holdCo(Money maximum, Money grip) {
        var capacity = DividendCapacity.NONE.toBuilder()
                .maximum(maximum)
                .tranches(List.of(DividendCapacity.Tranche.of(DividendType.ELIGIBLE, grip)))
                .build();
        return new CorporateFunding() {
            @Override
            public TaxYear taxYearOf(CorporationId corporationId, LocalDate day) {
                return TaxYear.containing(day, JUNE_30);
            }

            @Override
            public DividendCapacity capacity(CorporationId corporationId, LocalDate day) {
                return capacity;
            }
        };
    }

    /** 2026's books: HoldCo's dividends to the household from July 1, 2026, and the capital the year returned. */
    private static BookedFlows booked(Money paidFromJuly, List<HouseholdFlow.CorporateCapitalReturned> returned) {
        var booked = mock(BookedFlows.class);
        when(booked.dividendsPaidFrom(HOLDCO, ENDING_JUNE_2027.start())).thenReturn(paidFromJuly);
        when(booked.capitalReturned()).thenReturn(returned);
        return booked;
    }

    private static HouseholdFlow.CorporateCapitalReturned capitalReturned(LocalDate date, Money amount) {
        return HouseholdFlow.CorporateCapitalReturned.builder()
                .date(date)
                .amount(amount)
                .payerId(HOLDCO)
                .recipientId(PersonId.of("alex"))
                .reason(HouseholdFlow.Reason.PAYMENT)
                .origin(FlowOrigin.STRATEGY)
                .build();
    }
}
