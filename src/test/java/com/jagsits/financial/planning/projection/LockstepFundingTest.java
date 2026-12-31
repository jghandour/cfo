package com.jagsits.financial.planning.projection;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.corporation.projector.CorporateSimulation;
import com.jagsits.financial.planning.corporation.projector.CorporateYear;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.corporation.projector.LoansNotRepaid;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.funding.DividendCapacity;
import com.jagsits.financial.planning.funding.DividendReceived;
import com.jagsits.financial.planning.funding.Retyped;
import com.jagsits.financial.planning.household.funding.DividendSplit;
import com.jagsits.financial.planning.household.funding.FreezeRedemptions;
import com.jagsits.financial.planning.household.funding.TrustPaying;
import com.jagsits.financial.planning.household.projector.AccountSimulation;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.shareholder.ShareholderLoans;
import com.jagsits.financial.planning.trust.TrustPayout;
import com.jagsits.financial.planning.trust.TrustPayoutsToCorporations;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * The corporations' year in step with the household's draws (the owner's decision 2): a funding draw's part paid to a
 * trust is paid on by its T3 to a corporate beneficiary that day, and the corporations' run through a later day takes
 * it (CorporateFlow.FromTrust), as it takes a corporate co-holder's part. OpCo's $40,000 non-eligible draw on January
 * 1, half on the trust's shares; the trust pays HoldCo $10,000 of its $20,000.
 */
class LockstepFundingTest implements WithAssertions {

    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final TrustId TRUST = TrustId.of("family-trust");
    private static final AccountId LOAN = AccountId.of("holdco-loan-alex");
    private static final LocalDate DRAWN = LocalDate.parse("2026-01-01");
    private static final LocalDate LATER = LocalDate.parse("2026-03-01");
    private static final TaxYear TAX_YEAR = TaxYear.calendar(Year.of(2026));
    private static final MonthDay JUNE_30 = MonthDay.parse("--06-30");
    /** HoldCo's year ending June 30, 2026, which the household's year 2026 closes within it. */
    private static final TaxYear ENDING_JUNE_2026 = TaxYear.endingIn(Year.of(2026), JUNE_30);

    /** The T3's answer: half of each funding receipt to HoldCo, as income; what it was asked with, kept. */
    private final List<List<TrustReceipt>> asked = new ArrayList<>();

    private final TrustPayoutsToCorporations halfToHoldCo = new TrustPayoutsToCorporations() {
        @Override
        public boolean paysAny() {
            return true;
        }

        @Override
        public List<TrustPayout> paid(Year year, List<TrustReceipt> received) {
            return List.of();
        }

        @Override
        public List<TrustPayout> paidThrough(LocalDate through, List<TrustReceipt> funding) {
            asked.add(funding);
            return funding.stream()
                    .filter(r -> !r.date().isAfter(through))
                    .map(r -> TrustPayout.builder()
                            .trustId(r.trustId())
                            .payerId(r.payerId())
                            .date(r.date())
                            .type(r.type())
                            .personId(HOLDCO)
                            .taxpayerId(HOLDCO)
                            .kind(TrustPayout.Kind.TO_CORPORATION)
                            .amount(half(r))
                            .income(half(r))
                            .build())
                    .toList();
        }

        @Override
        public Set<CorporationId> reachedFrom(CorporationId payerId) {
            return payerId.equals(OPCO) ? Set.of(HOLDCO) : Set.of();
        }
    };

    @Test
    void aBeneficiaryTakesItsPartOfADrawOnTheDrawsDay() {
        var funding = funding(split(true));

        assertThat(fromTrusts(funding.drawnBefore(DRAWN).flows())).isEmpty();
        var after = funding.drawnBefore(DRAWN.plusDays(1));
        assertThat(fromTrusts(after.flows()))
                .containsExactly(CorporateFlow.FromTrust.builder()
                        .date(DRAWN)
                        .amount(Money.of(10_000))
                        .corporationId(HOLDCO)
                        .trustId(TRUST)
                        .payerId(OPCO)
                        .type(DividendType.NON_ELIGIBLE)
                        .character(TaxCharacter.fromTrust(DividendType.NON_ELIGIBLE))
                        .build());
        assertThat(after.unknown()).isEmpty();
        // The trust's receipt is the draw's part on its shares, by payer, day and type.
        assertThat(asked.getLast())
                .containsExactly(TrustReceipt.builder()
                        .trustId(TRUST)
                        .payerId(OPCO)
                        .date(DRAWN)
                        .type(DividendType.NON_ELIGIBLE)
                        .amount(Money.of(20_000))
                        .build());
    }

    /** A payer whose dividends aren't their days' is known only at the year's end, and so are its trusts' payouts. */
    @Test
    void aBeneficiaryOfAPayerNotKnownByTheDayWaitsForTheYearsEnd() {
        var after = funding(split(false)).drawnBefore(DRAWN.plusDays(1));

        assertThat(after.unknown()).containsExactlyInAnyOrder(OPCO, HOLDCO);
        assertThat(fromTrusts(after.flows())).isEmpty();
    }

    /**
     * A corporation whose years end December 31 has one segment, the year's split, assembled as the year's split was
     * before segments (R7b): the capital dividends on their days, each type over the days it was typed on, the trust's
     * part on its day. OpCo's draws: on January 1 $1,000 capital and $3,000 eligible, $500 non-eligible to the trust;
     * on March 1 $1,000 eligible and $2,000 non-eligible; the year's dividends by day not given (the year's end's day,
     * as before).
     */
    @Test
    void aSplitOfOneSegmentIsAssembledAsTheYearsSplit() {
        var january = Dividends.builder()
                .capital(Money.of(1_000))
                .eligible(Money.of(3_000))
                .nonEligible(Money.ZERO)
                .build();
        var march = Dividends.builder()
                .capital(Money.ZERO)
                .eligible(Money.of(1_000))
                .nonEligible(Money.of(2_000))
                .build();
        var segment = DividendSplit.Segment.builder()
                .taxYear(TAX_YEAR)
                .dividends(january.plus(march))
                .typesByDate(new TreeMap<>(Map.of(DRAWN, january, LATER, march)))
                .capitalByDate(new TreeMap<>(Map.of(DRAWN, Money.of(1_000))))
                .toOthers(List.of(toTrust(DRAWN, Money.of(500))))
                .build();
        var split = DividendSplit.builder()
                .dividends(january.plus(march))
                .byPerson(Map.of())
                .received(Map.of())
                .segments(List.of(segment))
                .build();

        var before = funding(split).drawnBefore(LATER.plusDays(1));

        assertThat(before.unknown()).isEmpty();
        assertThat(before.flows().stream()
                        .filter(f -> f instanceof CorporateFlow.Dividend)
                        .map(CorporateFlow.Dividend.class::cast)
                        .map(d -> d.date() + " " + d.type() + " " + d.amount() + " " + d.recipientId() + " "
                                + d.elected())
                        .toList())
                .containsExactly(
                        DRAWN + " CAPITAL " + Money.of(1_000) + " null false",
                        DRAWN + " ELIGIBLE " + Money.of(3_000) + " null false",
                        LATER + " ELIGIBLE " + Money.of(1_000) + " null false",
                        LATER + " NON_ELIGIBLE " + Money.of(2_000) + " null false",
                        DRAWN + " NON_ELIGIBLE " + Money.of(500) + " " + TRUST + " false");
    }

    /**
     * A June 30 HoldCo in step with the household: its year ending June 30, 2026 open as the household's 2026 starts on
     * June 15 (startHouseholdYear, no advance on the year's first day); the household's next day July 15 is after it, so
     * the year closes first, after June 30's draws, and only then is the year it opened run to the day (closeBefore,
     * then advance); August 3 starts a new month and advances alone, the next year end June 30, 2027.
     */
    @Test
    void aDayAfterAYearEndClosesTheYearBeforeItAdvances() {
        var simulation = juneThirtyHoldCo();
        var funding = funding(
                simulation,
                AccountSimulation.Drawn.builder()
                        .dividends(Map.of())
                        .dividendsByDate(Map.of())
                        .loanRepayments(List.of())
                        .build());

        funding.dayStarted(LocalDate.parse("2026-06-15"));
        funding.dayStarted(LocalDate.parse("2026-07-15"));
        funding.dayStarted(LocalDate.parse("2026-08-03"));

        var order = inOrder(simulation);
        order.verify(simulation).startHouseholdYear(eq(Year.of(2026)), any());
        order.verify(simulation).closeBefore(eq(LocalDate.parse("2026-07-15")), any(), any(), any());
        order.verify(simulation).advance(eq(LocalDate.parse("2026-07-15")), any(), any());
        order.verify(simulation).advance(eq(LocalDate.parse("2026-08-03")), any(), any());
        verify(simulation, times(1)).closeBefore(any(), any(), any(), any());
        verify(simulation, never()).advance(eq(LocalDate.parse("2026-06-15")), any(), any());
    }

    /**
     * Once HoldCo's year ending June 30, 2026 has closed, no day of it is asked of: its capacity and its loans'
     * repayable amount on June 30 throw. A July day's capacity is the next year's, worked out from the close: the
     * capacity of July 20 asked ahead on June 15 read the opening before the close, so it's worked out again after it
     * (dividendCapacity asked twice for the year ending June 30, 2027, never for the year closed).
     */
    @Test
    void aDayOfAYearClosedIsRefusedAndTheNextYearsCapacityIsWorkedOutFromTheClose() {
        var simulation = juneThirtyHoldCo();
        var endingJune2027 = TaxYear.endingIn(Year.of(2027), JUNE_30);
        when(simulation.dividendCapacity(eq(HOLDCO), any(), any())).thenReturn(DividendCapacity.NONE);
        var funding = funding(
                simulation,
                AccountSimulation.Drawn.builder()
                        .dividends(Map.of())
                        .dividendsByDate(Map.of())
                        .loanRepayments(List.of())
                        .build());
        var july20 = LocalDate.parse("2026-07-20");

        funding.dayStarted(LocalDate.parse("2026-06-15"));
        funding.capacity(HOLDCO, july20);
        funding.dayStarted(LocalDate.parse("2026-07-15"));
        funding.capacity(HOLDCO, july20);

        var june30 = LocalDate.parse("2026-06-30");
        assertThatThrownBy(() -> funding.capacity(HOLDCO, june30))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("closed on 2026-06-30");
        assertThatThrownBy(() -> funding.loanRepayable(HOLDCO, june30))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("closed on 2026-06-30");
        verify(simulation, times(2)).dividendCapacity(eq(HOLDCO), eq(endingJune2027), any());
        verify(simulation, never()).dividendCapacity(eq(HOLDCO), eq(ENDING_JUNE_2026), any());
    }

    /**
     * The household's split of HoldCo's dividends in two segments, its years ending June 30, 2026 and 2027: $1,000
     * capital on March 1 and $2,000 eligible on May 1, of which HoldCo's year elects $500 non-eligible (s. 185.1(2)),
     * in the first; $3,000 non-eligible on September 1 in the second. On July 15 the first year closes: its segment is
     * frozen (its flows exactly its days', the election within May 1's eligible, none unknown) and its receipts given
     * before the close. At the year's end only the second segment is assembled (September's $3,000, nothing of March or
     * May), each year's receipts and shortfall its own: the closed year's draws, $1,000 + $2,000 = $3,000, short $500
     * at its close, cap its year at $2,500; the year ending June 30, 2027, open past December 31, is carried to its
     * close (no receipts given for it, no cap), and the calendar receipts never given at once. The calendar T5 figures
     * are the two segments' sums: $1,000 capital, $1,500 eligible, $3,500 non-eligible.
     */
    @Test
    void aYearClosingWithTheHouseholdsDividendsInItFreezesItsSegmentAndCloses() {
        var simulation = juneThirtyHoldCo();
        var endingJune2027 = TaxYear.endingIn(Year.of(2027), JUNE_30);
        when(simulation.statedCapitalLeft(any(), any())).thenReturn(Money.ZERO);
        when(simulation.dividendSolvencyStatedCapitalFloor(any(), any())).thenReturn(Money.ZERO);
        var march1 = LocalDate.parse("2026-03-01");
        var may1 = LocalDate.parse("2026-05-01");
        var july15 = LocalDate.parse("2026-07-15");
        var september1 = LocalDate.parse("2026-09-01");
        var capital = Dividends.of(DividendType.CAPITAL, Money.of(1_000));
        var eligible = Dividends.of(DividendType.ELIGIBLE, Money.of(2_000));
        var nonEligible = Dividends.of(DividendType.NON_ELIGIBLE, Money.of(3_000));
        var first = DividendSplit.Segment.builder()
                .taxYear(ENDING_JUNE_2026)
                .dividends(Dividends.builder()
                        .capital(Money.of(1_000))
                        .eligible(Money.of(1_500))
                        .nonEligible(Money.of(500))
                        .build())
                .typesByDate(new TreeMap<>(Map.of(march1, capital, may1, eligible)))
                .capitalByDate(new TreeMap<>(Map.of(march1, Money.of(1_000))))
                .elected(Money.of(500))
                .build();
        var second = DividendSplit.Segment.builder()
                .taxYear(endingJune2027)
                .dividends(nonEligible)
                .typesByDate(new TreeMap<>(Map.of(september1, nonEligible)))
                .build();
        var alex = PersonId.of("alex");
        var inFirst = List.of(received(alex, march1, capital), received(alex, may1, eligible));
        var inSecond = received(alex, september1, nonEligible);
        var byDate = new TreeMap<LocalDate, Money>(Map.of(march1, Money.of(1_000), may1, Money.of(2_000)));
        var drawn = new AtomicReference<>(drawn(withSegments(List.of(first)), byDate));
        var limits = new DrawLimits();
        var funding = funding(simulation, drawn::get, limits);
        funding.receivedIn(
                (id, taxYear) -> id.equals(HOLDCO) && taxYear.equals(ENDING_JUNE_2026) ? inFirst : List.of());

        funding.dayStarted(march1);
        funding.dayStarted(may1);
        funding.dayStarted(july15);

        @SuppressWarnings("unchecked") // A captor of a generic list.
        ArgumentCaptor<List<CorporateFlow.Scheduled>> closing = ArgumentCaptor.forClass(List.class);
        @SuppressWarnings("unchecked") // A captor of a generic set.
        ArgumentCaptor<Set<CorporationId>> unknown = ArgumentCaptor.forClass(Set.class);
        var order = inOrder(simulation);
        order.verify(simulation).receivedByPeople(HOLDCO, ENDING_JUNE_2026, inFirst);
        order.verify(simulation).closeBefore(eq(july15), closing.capture(), unknown.capture(), any());
        assertThat(dividends(closing.getValue()))
                .containsExactly(
                        march1 + " CAPITAL " + Money.of(1_000) + " false",
                        may1 + " ELIGIBLE " + Money.of(1_500) + " false",
                        may1 + " NON_ELIGIBLE " + Money.of(500) + " true");
        assertThat(unknown.getValue()).isEmpty();

        var both = withSegments(List.of(first, second));
        var all = new TreeMap<>(byDate);
        all.put(september1, Money.of(3_000));
        drawn.set(drawn(both, all));
        funding.dayStarted(september1);
        var row = mock(CorporateYear.class);
        when(row.netAssets()).thenReturn(Money.of(100_000));
        when(row.shortfall()).thenReturn(Money.of(500));
        var stepped = mock(CorporationsYear.class);
        when(stepped.getCorporation(HOLDCO)).thenReturn(row);
        when(stepped.retyped()).thenReturn(Map.of());
        when(simulation.yearEnded(eq(Year.of(2026)), any(), any())).thenReturn(stepped);
        var receipts = new ArrayList<>(inFirst);
        receipts.add(inSecond);

        funding.yearEnded(
                Year.of(2026),
                Map.of(HOLDCO, both.toBuilder().receipts(receipts).build()),
                Map.of(HOLDCO, all),
                List.of(),
                List.of(),
                Map.of());

        assertThat(both.dividends())
                .isEqualTo(Dividends.builder()
                        .capital(Money.of(1_000))
                        .eligible(Money.of(1_500))
                        .nonEligible(Money.of(3_500))
                        .build());
        @SuppressWarnings("unchecked") // A captor of a generic list.
        ArgumentCaptor<List<CorporateFlow.Scheduled>> yearEnd = ArgumentCaptor.forClass(List.class);
        verify(simulation).yearEnded(eq(Year.of(2026)), yearEnd.capture(), any());
        assertThat(dividends(yearEnd.getValue()))
                .containsExactly(september1 + " NON_ELIGIBLE " + Money.of(3_000) + " false");
        verify(simulation, never()).receivedByPeople(eq(Year.of(2026)), any());
        verify(simulation, never()).receivedByPeople(eq(HOLDCO), eq(endingJune2027), any());
        assertThat(limits.find(HOLDCO, ENDING_JUNE_2026)).contains(Money.of(2_500));
        assertThat(limits.find(HOLDCO, endingJune2027)).isEmpty();
    }

    /**
     * OpCo, a December 31 payer whose draws aren't typed by day, paid HoldCo $1,000 non-eligible on its class on May 1:
     * HoldCo's year ending June 30, 2026 closes on July 15 with that part (OpCo's later sharing reaching none of it),
     * HoldCo itself not among the unknown at its close; OpCo still is.
     */
    @Test
    void aPayersPartToAClosingRecipientIsFrozenWithIt() {
        var simulation = juneThirtyHoldCo();
        when(simulation.taxYearOf(eq(OPCO), any())).thenReturn(TAX_YEAR);
        var may1 = LocalDate.parse("2026-05-01");
        var july15 = LocalDate.parse("2026-07-15");
        var nonEligible = Dividends.of(DividendType.NON_ELIGIBLE, Money.of(4_000));
        // Not typed by day: the year's end shares OpCo's $4,000 among its days.
        var opco = DividendSplit.builder()
                .dividends(nonEligible)
                .byPerson(Map.of())
                .received(Map.of())
                .segments(List.of(DividendSplit.Segment.builder()
                        .taxYear(TAX_YEAR)
                        .dividends(nonEligible)
                        .toOthers(List.of(DividendSplit.ToHolder.builder()
                                .holderId(HOLDCO)
                                .shareClassId(ShareClassId.of("common"))
                                .date(may1)
                                .dividends(Dividends.of(DividendType.NON_ELIGIBLE, Money.of(1_000)))
                                .build()))
                        .build()))
                .build();
        var drawn = AccountSimulation.Drawn.builder()
                .dividends(Map.of(OPCO, opco))
                .dividendsByDate(Map.of(OPCO, new TreeMap<>(Map.of(may1, Money.of(4_000)))))
                .loanRepayments(List.of())
                .build();
        var funding = funding(simulation, () -> drawn);

        funding.dayStarted(may1);
        funding.dayStarted(july15);

        @SuppressWarnings("unchecked") // A captor of a generic list.
        ArgumentCaptor<List<CorporateFlow.Scheduled>> closing = ArgumentCaptor.forClass(List.class);
        @SuppressWarnings("unchecked") // A captor of a generic set.
        ArgumentCaptor<Set<CorporationId>> unknown = ArgumentCaptor.forClass(Set.class);
        verify(simulation).closeBefore(eq(july15), closing.capture(), unknown.capture(), any());
        assertThat(closing.getValue().stream()
                        .filter(f -> f instanceof CorporateFlow.Dividend)
                        .map(CorporateFlow.Dividend.class::cast)
                        .map(d -> d.date() + " " + d.corporationId() + " " + d.type() + " " + d.amount() + " "
                                + d.recipientId())
                        .toList())
                .containsExactly(may1 + " " + OPCO + " NON_ELIGIBLE " + Money.of(1_000) + " " + HOLDCO);
        assertThat(unknown.getValue()).containsExactly(OPCO);
    }

    /** A segment of HoldCo's not typed by day can't be frozen: its close throws, naming its year, and isn't asked. */
    @Test
    void aClosingSegmentNotTypedByDayIsRefused() {
        var simulation = juneThirtyHoldCo();
        var june10 = LocalDate.parse("2026-06-10");
        var drawnOn = Dividends.of(DividendType.NON_ELIGIBLE, Money.of(1_000));
        var split = withSegments(List.of(DividendSplit.Segment.builder()
                .taxYear(ENDING_JUNE_2026)
                .dividends(drawnOn)
                .build()));
        var funding = funding(simulation, () -> drawn(split, new TreeMap<>(Map.of(june10, Money.of(1_000)))));

        funding.dayStarted(june10);
        assertThatThrownBy(() -> funding.dayStarted(LocalDate.parse("2026-07-15")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("from 2025-07-01 to 2026-06-30")
                .hasMessageContaining("aren't typed by day");
        verify(simulation, never()).closeBefore(any(), any(), any(), any());
    }

    /**
     * HoldCo, June 30, has a capacity of $100,000 at its close of June 30, 2026 (the simulation's: its state at its
     * last year end less the declared dividends dated in the year asked), and the plan declares it a $20,000
     * non-eligible dividend on March 1, 2027. The household draws $30,000 non-eligible on September 1, 2026.
     *
     * <p>Asked on October 15, 2026, the year ending June 30, 2027's capacity takes off March 1, 2027's declared
     * dividend, of the household's next year: $100,000 - $20,000 = $80,000 (September's $30,000 is this household
     * year's own draw, which its tiers count). Asked on February 1, 2027, in the household's next year, the same
     * taxation year's capacity is the same $100,000 - $20,000 = $80,000, from the same close: September's $30,000 is
     * still the household's to count, its 2027 books starting from what its 2026 drew on the year (EarlierDrawsTest:
     * $80,000 - $30,000 = $50,000 left to pay), never taken off twice. Its loans' repayable amount in that year, asked
     * then, is the simulation's $40,000 from the same close, the household's 2026 having repaid nothing on them.
     */
    @Test
    void aTaxationYearsCapacityTakesOffItsDeclaredDividendsOfTheNextHouseholdYear() {
        var simulation = juneThirtyHoldCo();
        var endingJune2027 = TaxYear.endingIn(Year.of(2027), JUNE_30);
        when(simulation.statedCapitalLeft(any(), any())).thenReturn(Money.ZERO);
        when(simulation.dividendSolvencyStatedCapitalFloor(any(), any())).thenReturn(Money.ZERO);
        when(simulation.loanRepaymentCapacity(eq(HOLDCO), any())).thenReturn(Money.of(40_000));
        when(simulation.dividendCapacity(eq(HOLDCO), any(), any())).thenAnswer(invocation -> {
            TaxYear taxYear = invocation.getArgument(1);
            List<CorporateFlow.Scheduled> flows = invocation.getArgument(2);
            var declared = flows.stream()
                    .filter(f -> f instanceof CorporateFlow.Dividend
                            && f.corporationId().equals(HOLDCO)
                            && taxYear.contains(f.date()))
                    .map(CorporateFlow::amount)
                    .collect(Money.summing());
            return DividendCapacity.NONE.toBuilder()
                    .maximum(Money.of(100_000).minus(declared))
                    .build();
        });
        var march1 = LocalDate.parse("2027-03-01");
        var declared = CorporateFlow.Dividend.builder()
                .date(march1)
                .amount(Money.of(20_000))
                .corporationId(HOLDCO)
                .type(DividendType.NON_ELIGIBLE)
                .origin(FlowOrigin.SCHEDULED)
                .build();
        var september1 = LocalDate.parse("2026-09-01");
        var nonEligible = Dividends.of(DividendType.NON_ELIGIBLE, Money.of(30_000));
        var split = withSegments(List.of(DividendSplit.Segment.builder()
                .taxYear(endingJune2027)
                .dividends(nonEligible)
                .typesByDate(new TreeMap<>(Map.of(september1, nonEligible)))
                .build()));
        var byDate = new TreeMap<LocalDate, Money>(Map.of(september1, Money.of(30_000)));
        var funding = funding(simulation, () -> drawn(split, byDate), new DrawLimits(), List.of(declared));

        funding.dayStarted(september1);
        var october15 = LocalDate.parse("2026-10-15");
        funding.dayStarted(october15);

        assertThat(funding.capacity(HOLDCO, october15).maximum()).isEqualTo(Money.of(80_000));

        var row = mock(CorporateYear.class);
        when(row.netAssets()).thenReturn(Money.of(100_000));
        when(row.shortfall()).thenReturn(Money.ZERO);
        var stepped = mock(CorporationsYear.class);
        when(stepped.getCorporation(HOLDCO)).thenReturn(row);
        when(stepped.retyped()).thenReturn(Map.of());
        when(simulation.yearEnded(eq(Year.of(2026)), any(), any())).thenReturn(stepped);
        funding.yearEnded(Year.of(2026), Map.of(HOLDCO, split), Map.of(HOLDCO, byDate), List.of(), List.of(), Map.of());
        funding.startYear(Year.of(2027), Map.of());

        var february1 = LocalDate.parse("2027-02-01");
        assertThat(funding.capacity(HOLDCO, february1).maximum()).isEqualTo(Money.of(80_000));
        assertThat(funding.loanRepayable(HOLDCO, february1)).isEqualTo(Money.of(40_000));
    }

    /**
     * HoldCo, June 30, can repay $50,000 on its loans in its year ending June 30, 2027 (the simulation's, from its
     * close of June 30, 2026). Its SCHEDULED loan repays $5,000 on November 30, 2026, decided as the household's 2026
     * starts, and the household draws nothing else on it: no dividend, no repayment of its own. Asked on February 1,
     * 2027, in the household's next year, what the same taxation year can still repay is $50,000 - $5,000 = $45,000:
     * the year's end carries what the year repaid on its loans, a SCHEDULED date's alone included.
     *
     * <p>The funding's arithmetic alone: no day of 2026 is started, so the year ending June 30, 2026 never closes here.
     * In a driven run from before June 30, 2026 that close comes between and throws (closedBefore, M8: November's
     * repayment was decided as 2026 started, before it); the figures are those of a plan starting after June 30, 2026,
     * until the year-start decisions are sized from the last run's close.
     */
    @Test
    void aCarriedYearsRepayableIsLessAScheduledRepaymentOfTheYearBefore() {
        var simulation = juneThirtyHoldCo();
        when(simulation.loanRepaymentCapacity(eq(HOLDCO), any())).thenReturn(Money.of(50_000));
        var stepped = mock(CorporationsYear.class);
        when(stepped.retyped()).thenReturn(Map.of());
        when(simulation.yearEnded(eq(Year.of(2026)), any(), any())).thenReturn(stepped);
        var funding = fundingWithLoan(
                simulation, List.of(scheduledRepayment(LocalDate.parse("2026-11-30"), Money.of(5_000))));

        funding.startYear(Year.of(2026), Map.of());
        funding.yearEnded(Year.of(2026), Map.of(), Map.of(), List.of(), List.of(), Map.of());
        funding.startYear(Year.of(2027), Map.of());

        assertThat(funding.loanRepayable(HOLDCO, LocalDate.parse("2027-02-01"))).isEqualTo(Money.of(45_000));
    }

    /**
     * The same $50,000 of the year ending June 30, 2027, with $5,000 repaid on the SCHEDULED date November 30, 2026 and
     * $12,000 the household's funding order drew on the loan on October 1, 2026. The loan's next SCHEDULED date, March
     * 31, 2027, in the same taxation year and the household's next year, is due $60,000: it repays what the year can
     * still repay, $50,000 - $5,000 - $12,000 = $33,000, paid into Alex's chequing account, and the year can repay
     * nothing more ($33,000 - $33,000 = $0 on April 1, 2027).
     *
     * <p>The funding's arithmetic alone: no day of 2026 is started, so the year ending June 30, 2026 never closes here.
     * In a driven run from before June 30, 2026 that close comes between and throws (closedBefore, M8: November's
     * repayment was decided as 2026 started, before it); the figures are those of a plan starting after June 30, 2026,
     * until the year-start decisions are sized from the last run's close.
     */
    @Test
    void aScheduledRepaymentOfACarriedYearRepaysWhatTheYearBeforeLeftOfIt() {
        var simulation = juneThirtyHoldCo();
        when(simulation.loanRepaymentCapacity(eq(HOLDCO), any())).thenReturn(Money.of(50_000));
        var stepped = mock(CorporationsYear.class);
        when(stepped.retyped()).thenReturn(Map.of());
        when(simulation.yearEnded(eq(Year.of(2026)), any(), any())).thenReturn(stepped);
        var funding = fundingWithLoan(
                simulation,
                List.of(
                        scheduledRepayment(LocalDate.parse("2026-11-30"), Money.of(5_000)),
                        scheduledRepayment(LocalDate.parse("2027-03-31"), Money.of(60_000))));
        var drew = HouseholdFlow.LoanRepayment.builder()
                .date(LocalDate.parse("2026-10-01"))
                .amount(Money.of(12_000))
                .payerId(HOLDCO)
                .loanAccountId(LOAN)
                .shareholderId(PersonId.of("alex"))
                .origin(FlowOrigin.STRATEGY)
                .build();

        funding.startYear(Year.of(2026), Map.of());
        funding.yearEnded(Year.of(2026), Map.of(), Map.of(), List.of(drew), List.of(), Map.of());
        var decided = funding.startYear(Year.of(2027), Map.of());

        assertThat(decided).singleElement().satisfies(flow -> {
            assertThat(flow.date()).isEqualTo(LocalDate.parse("2027-03-31"));
            assertThat(flow.amount()).isEqualTo(Money.of(33_000));
        });
        assertThat(funding.loanRepayable(HOLDCO, LocalDate.parse("2027-04-01"))).isEqualTo(Money.ZERO);
    }

    /**
     * HoldCo's year ending June 30, 2026 retypes $1,000 of the household's capital dividend of October 1, 2025 at its
     * close: a part of the household's year before, which the year's end hands the household as it hands one dated
     * March 1, 2026, of the household's own year (CorporateRun.endYear splits them by year, RetypedByYear, the year
     * before's retyped in its own books: RetypedYearBeforeTest).
     */
    @Test
    void aRetypeOfTheHouseholdsYearBeforeIsHandedOn() {
        var moved = Dividends.of(DividendType.NON_ELIGIBLE, Money.of(1_000));
        var october1 = Retyped.builder()
                .date(LocalDate.parse("2025-10-01"))
                .moved(moved)
                .build();
        var march1 = Retyped.builder().date(LATER).moved(moved).build();

        var simulation = juneThirtyHoldCo();
        var stepped = mock(CorporationsYear.class);
        when(stepped.retyped()).thenReturn(Map.of(HOLDCO, List.of(october1)));
        when(simulation.yearEnded(eq(Year.of(2026)), any(), any())).thenReturn(stepped);
        var funding = funding(
                simulation,
                AccountSimulation.Drawn.builder()
                        .dividends(Map.of())
                        .dividendsByDate(Map.of())
                        .loanRepayments(List.of())
                        .build());
        assertThat(funding.yearEnded(Year.of(2026), Map.of(), Map.of(), List.of(), List.of(), Map.of()))
                .containsExactly(entry(HOLDCO, List.of(october1)));

        var inTheYear = juneThirtyHoldCo();
        var steppedInTheYear = mock(CorporationsYear.class);
        when(steppedInTheYear.retyped()).thenReturn(Map.of(HOLDCO, List.of(march1)));
        when(inTheYear.yearEnded(eq(Year.of(2026)), any(), any())).thenReturn(steppedInTheYear);
        var fundingInTheYear = funding(
                inTheYear,
                AccountSimulation.Drawn.builder()
                        .dividends(Map.of())
                        .dividendsByDate(Map.of())
                        .loanRepayments(List.of())
                        .build());
        assertThat(fundingInTheYear.yearEnded(Year.of(2026), Map.of(), Map.of(), List.of(), List.of(), Map.of()))
                .containsExactly(entry(HOLDCO, List.of(march1)));
    }

    /**
     * HoldCo's loan repayments of its year ending June 30, 2027, worked out on June 15, 2026 (September 1's, asked
     * ahead) from the opening before the close ($5,000), are refreshed once its year ending June 30, 2026 closes on
     * July 15 (now $8,000 from the real close; M8).
     */
    @Test
    void aLaterYearsLoanRepaymentsAreRefreshedAfterTheClose() {
        var simulation = juneThirtyHoldCo();
        when(simulation.loanRepaymentCapacity(eq(HOLDCO), any()))
                .thenReturn(Money.of(5_000))
                .thenReturn(Money.of(8_000));
        var funding = funding(
                simulation,
                AccountSimulation.Drawn.builder()
                        .dividends(Map.of())
                        .dividendsByDate(Map.of())
                        .loanRepayments(List.of())
                        .build());

        funding.dayStarted(LocalDate.parse("2026-06-15"));
        assertThat(funding.loanRepayable(HOLDCO, LocalDate.parse("2026-09-01"))).isEqualTo(Money.of(5_000));

        funding.dayStarted(LocalDate.parse("2026-07-15"));
        assertThat(funding.loanRepayable(HOLDCO, LocalDate.parse("2026-09-01"))).isEqualTo(Money.of(8_000));
    }

    /**
     * M8 (Run 2+): HoldCo (June 30) has a SCHEDULED repayment of $10,000 on March 15, 2026 (in FY2026) and Alex dies
     * on August 15, 2026 (in FY2027). On Run 2, {@code loanOwed(LOAN, FY2027)} already reflects the June 30 close
     * ($40,000 after March 15's $10,000 repayment), so {@code startYear} must not subtract March 15's FY2026 repayment
     * a second time from August 15's FY2027 death call.
     */
    @Test
    void deathCallAfterMidYearCloseDoesNotDoubleSubtractEarlierTaxYearsScheduledRepayment() {
        var endingJune2027 = TaxYear.endingIn(Year.of(2027), JUNE_30);
        var simulation = juneThirtyHoldCo();
        when(simulation.loanRepaymentCapacity(eq(HOLDCO), eq(ENDING_JUNE_2026))).thenReturn(Money.of(50_000));
        when(simulation.loanOwed(eq(LOAN), eq(endingJune2027))).thenReturn(Money.of(40_000));
        var funding = new LockstepFunding(
                simulation,
                List.of(),
                List.of(ShareholderLoans.Repayment.builder()
                        .date(LocalDate.parse("2026-03-15"))
                        .corporationId(HOLDCO)
                        .loanAccountId(LOAN)
                        .credits(Money.of(10_000))
                        .recipients(List.of(AccountId.of("alex-chequing")))
                        .build()),
                List.of(ShareholderLoans.Call.builder()
                        .date(LocalDate.parse("2026-08-15"))
                        .corporationId(HOLDCO)
                        .loanAccountId(LOAN)
                        .shareholderId(PersonId.of("alex"))
                        .to(AccountId.of("alex-chequing"))
                        .build()),
                new DrawLimits(),
                Map.of(HOLDCO, Money.ZERO),
                TrustPaying.NONE,
                TrustPayoutsToCorporations.NONE,
                FreezeRedemptions.NONE);

        var decided = funding.startYear(Year.of(2026), Map.of());

        assertThat(decided)
                .filteredOn(HouseholdFlow.LoanRepayment.class::isInstance)
                .singleElement()
                .satisfies(flow -> {
                    assertThat(flow.date()).isEqualTo(LocalDate.parse("2026-08-15"));
                    assertThat(flow.amount()).isEqualTo(Money.of(40_000));
                });
    }

    /**
     * A year ending October 15, 2026: the household's days October 1, October 10 and October 20 are all of one month,
     * so October 10 advances nothing; October 20 is past the year end, and its close alone advances the open years, to
     * October 20, after closeBefore.
     */
    @Test
    void aCloseInTheMonthOfTheDayBeforeItAdvancesOnTheClose() {
        var october15 = MonthDay.parse("--10-15");
        var closing = TaxYear.endingIn(Year.of(2026), october15);
        var simulation = mock(CorporateSimulation.class);
        var lastDay = new AtomicReference<>(closing.end());
        when(simulation.nextLastDay()).thenAnswer(_ -> lastDay.get());
        when(simulation.lastDayOf(any(), any()))
                .thenAnswer(inv -> inv.<TaxYear>getArgument(1).end());
        when(simulation.closeBefore(any(), any(), any(), any())).thenAnswer(_ -> {
            lastDay.set(TaxYear.endingIn(Year.of(2027), october15).end());
            return Map.of(HOLDCO, closing);
        });
        when(simulation.taxYearOf(eq(HOLDCO), any()))
                .thenAnswer(invocation -> TaxYear.containing(invocation.getArgument(1), october15));
        var funding = funding(
                simulation,
                AccountSimulation.Drawn.builder()
                        .dividends(Map.of())
                        .dividendsByDate(Map.of())
                        .loanRepayments(List.of())
                        .build());
        var october20 = LocalDate.parse("2026-10-20");

        funding.dayStarted(LocalDate.parse("2026-10-01"));
        funding.dayStarted(LocalDate.parse("2026-10-10"));
        funding.dayStarted(october20);

        var order = inOrder(simulation);
        order.verify(simulation).closeBefore(eq(october20), any(), any(), any());
        order.verify(simulation).advance(eq(october20), any(), any());
        verify(simulation, times(1)).closeBefore(any(), any(), any(), any());
        verify(simulation, times(1)).advance(any(), any(), any());
    }

    /**
     * A December 31 HoldCo's segment, $2,000 eligible on May 1 of which its year elects $500 non-eligible (s.
     * 185.1(2)): its net assets on December 31 (a freeze redemption that day) read the year's draws before January 1,
     * as when every year ends December 31: the day's typing, $2,000 eligible, the year end's election none of it. Its
     * year ended before January 1 but on the household's last day, so it isn't taken as a close takes a segment (whole,
     * $1,500 eligible and $500 elected non-eligible).
     */
    @Test
    void aDecember31SegmentReadOnItsLastDayHasNoElection() {
        var simulation = mock(CorporateSimulation.class);
        when(simulation.taxYearOf(eq(HOLDCO), any())).thenReturn(TAX_YEAR);
        var may1 = LocalDate.parse("2026-05-01");
        var segment = DividendSplit.Segment.builder()
                .taxYear(TAX_YEAR)
                .dividends(Dividends.of(DividendType.ELIGIBLE, Money.of(1_500))
                        .plus(Dividends.of(DividendType.NON_ELIGIBLE, Money.of(500))))
                .typesByDate(new TreeMap<>(Map.of(may1, Dividends.of(DividendType.ELIGIBLE, Money.of(2_000)))))
                .elected(Money.of(500))
                .build();
        var funding = funding(
                simulation, drawn(withSegments(List.of(segment)), new TreeMap<>(Map.of(may1, Money.of(2_000)))));

        funding.netAssetsOn(HOLDCO, LocalDate.parse("2026-12-31"));

        @SuppressWarnings("unchecked") // A captor of a generic list.
        ArgumentCaptor<List<CorporateFlow.Scheduled>> flows = ArgumentCaptor.forClass(List.class);
        verify(simulation).netAssetsOn(eq(HOLDCO), eq(LocalDate.parse("2026-12-31")), flows.capture());
        assertThat(dividends(flows.getValue())).containsExactly(may1 + " ELIGIBLE " + Money.of(2_000) + " false");
    }

    private static DividendSplit withSegments(List<DividendSplit.Segment> segments) {
        var dividends = Dividends.NONE;
        for (var segment : segments) {
            dividends = dividends.plus(segment.dividends());
        }
        return DividendSplit.builder()
                .dividends(dividends)
                .byPerson(Map.of())
                .received(Map.of())
                .segments(segments)
                .build();
    }

    private static AccountSimulation.Drawn drawn(DividendSplit split, SortedMap<LocalDate, Money> byDate) {
        return AccountSimulation.Drawn.builder()
                .dividends(Map.of(HOLDCO, split))
                .dividendsByDate(Map.of(HOLDCO, byDate))
                .loanRepayments(List.of())
                .build();
    }

    private static DividendReceived received(PersonId person, LocalDate date, Dividends dividends) {
        return DividendReceived.builder()
                .personId(person)
                .payerId(HOLDCO)
                .date(date)
                .dividends(dividends)
                .build();
    }

    /** The household's dividends among the flows: each one's day, type, amount and whether elected. */
    private static List<String> dividends(List<CorporateFlow.Scheduled> flows) {
        return flows.stream()
                .filter(f -> f instanceof CorporateFlow.Dividend d && d.recipientId() == null && d.holderId() == null)
                .map(CorporateFlow.Dividend.class::cast)
                .map(d -> d.date() + " " + d.type() + " " + d.amount() + " " + d.elected())
                .toList();
    }

    /**
     * A simulation holding HoldCo's year ending June 30, 2026 open until it's closed (closeBefore), then the next,
     * ending June 30, 2027; HoldCo's years by its June 30 year end.
     */
    private static CorporateSimulation juneThirtyHoldCo() {
        var simulation = mock(CorporateSimulation.class);
        var lastDay = new AtomicReference<>(ENDING_JUNE_2026.end());
        when(simulation.nextLastDay()).thenAnswer(_ -> lastDay.get());
        when(simulation.lastDayOf(any(), any()))
                .thenAnswer(inv -> inv.<TaxYear>getArgument(1).end());
        when(simulation.closeBefore(any(), any(), any(), any())).thenAnswer(_ -> {
            lastDay.set(TaxYear.endingIn(Year.of(2027), JUNE_30).end());
            return Map.of(HOLDCO, ENDING_JUNE_2026);
        });
        when(simulation.taxYearOf(eq(HOLDCO), any()))
                .thenAnswer(invocation -> TaxYear.containing(invocation.getArgument(1), JUNE_30));
        when(simulation.realPropertyLessStaticDebt(any(), any())).thenReturn(Money.ZERO);
        return simulation;
    }

    /**
     * Alex dies on March 15, 2027, HoldCo's loan called then: its ledger owed $40,000 as its year ending June 30, 2027
     * began, and the household's 2026 drew $12,000 on it on October 1, 2026, in that year: the call is for $40,000 -
     * $12,000 = $28,000. A death on August 15, 2027, past the year end within the household's year, isn't known as the
     * year starts (the simulation's refusal, naming M8, passed on).
     */
    @Test
    void aLoanCalledAtADeathInACarriedYearOwesItsLedgerLessTheYearBeforesRepayments() {
        var endingJune2027 = TaxYear.endingIn(Year.of(2027), JUNE_30);
        var endingJune2028 = TaxYear.endingIn(Year.of(2028), JUNE_30);
        var drew = HouseholdFlow.LoanRepayment.builder()
                .date(LocalDate.parse("2026-10-01"))
                .amount(Money.of(12_000))
                .payerId(HOLDCO)
                .loanAccountId(LOAN)
                .shareholderId(PersonId.of("alex"))
                .origin(FlowOrigin.STRATEGY)
                .build();
        for (var death : List.of(LocalDate.parse("2027-03-15"), LocalDate.parse("2027-08-15"))) {
            var simulation = juneThirtyHoldCo();
            when(simulation.loanOwed(eq(LOAN), eq(endingJune2027))).thenReturn(Money.of(40_000));
            when(simulation.loanOwed(eq(LOAN), eq(endingJune2028)))
                    .thenThrow(new IllegalStateException("not known before the close: M8"));
            var stepped = mock(CorporationsYear.class);
            when(stepped.retyped()).thenReturn(Map.of());
            when(simulation.yearEnded(eq(Year.of(2026)), any(), any())).thenReturn(stepped);
            var funding = new LockstepFunding(
                    simulation,
                    List.of(),
                    List.of(),
                    List.of(ShareholderLoans.Call.builder()
                            .date(death)
                            .corporationId(HOLDCO)
                            .loanAccountId(LOAN)
                            .shareholderId(PersonId.of("alex"))
                            .to(AccountId.of("alex-chequing"))
                            .build()),
                    new DrawLimits(),
                    Map.of(HOLDCO, Money.ZERO),
                    TrustPaying.NONE,
                    TrustPayoutsToCorporations.NONE,
                    FreezeRedemptions.NONE);
            funding.startYear(Year.of(2026), Map.of());
            funding.yearEnded(Year.of(2026), Map.of(), Map.of(), List.of(drew), List.of(), Map.of());

            if (death.isAfter(endingJune2027.end())) {
                assertThatThrownBy(() -> funding.startYear(Year.of(2027), Map.of()))
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("M8");
            } else {
                assertThat(funding.startYear(Year.of(2027), Map.of()))
                        .singleElement()
                        .satisfies(flow -> {
                            assertThat(flow.date()).isEqualTo(death);
                            assertThat(flow.amount()).isEqualTo(Money.of(28_000));
                        });
            }
        }
    }

    /**
     * HoldCo, June 30, can repay $50,000 on its loans in its year ending June 30, 2026; its loan's SCHEDULED date March
     * 31, 2026 is due $60,000 and repays $50,000, $10,000 short. The household's first day after the year end, July 15,
     * closes the year, and the close is given the shortfall on its date ($60,000 - $50,000 = $10,000 on March 31,
     * 2026), which the simulation warns HoldCo of in that year (LoansNotRepaidTest), not at the household's year end.
     */
    @Test
    void aScheduledDatesShortfallIsGivenTheCloseOfItsTaxationYear() {
        var simulation = juneThirtyHoldCo();
        when(simulation.loanRepaymentCapacity(eq(HOLDCO), any())).thenReturn(Money.of(50_000));
        var march31 = LocalDate.parse("2026-03-31");
        var funding = fundingWithLoan(simulation, List.of(scheduledRepayment(march31, Money.of(60_000))));
        funding.startYear(Year.of(2026), Map.of());
        funding.drawnSoFar(() -> AccountSimulation.Drawn.builder()
                .dividends(Map.of())
                .dividendsByDate(Map.of())
                .loanRepayments(List.of())
                .build());

        funding.dayStarted(LocalDate.parse("2026-06-15"));
        funding.dayStarted(LocalDate.parse("2026-07-15"));

        var notRepaid = ArgumentCaptor.forClass(LoansNotRepaid.class);
        verify(simulation).closeBefore(eq(LocalDate.parse("2026-07-15")), any(), any(), notRepaid.capture());
        assertThat(notRepaid.getValue().scheduled())
                .containsExactly(entry(LOAN, new TreeMap<>(Map.of(march31, Money.of(10_000)))));
        assertThat(notRepaid.getValue().asked()).isEmpty();
    }

    /** A SCHEDULED date of HoldCo's loan from Alex, due {@code credits}, paid into Alex's chequing account. */
    private static ShareholderLoans.Repayment scheduledRepayment(LocalDate date, Money credits) {
        return ShareholderLoans.Repayment.builder()
                .date(date)
                .credits(credits)
                .corporationId(HOLDCO)
                .loanAccountId(LOAN)
                .recipients(List.of(AccountId.of("alex-chequing")))
                .build();
    }

    /** A funding in step with the simulation, HoldCo's loan repaying on the SCHEDULED dates given; no year started. */
    private static LockstepFunding fundingWithLoan(
            CorporateSimulation simulation, List<ShareholderLoans.Repayment> scheduled) {
        return new LockstepFunding(
                simulation,
                List.of(),
                scheduled,
                List.of(),
                new DrawLimits(),
                Map.of(HOLDCO, Money.ZERO),
                TrustPaying.NONE,
                TrustPayoutsToCorporations.NONE,
                FreezeRedemptions.NONE);
    }

    /** The household's 2026 in step with the simulation, its draws so far {@code drawn}. */
    private static LockstepFunding funding(CorporateSimulation simulation, AccountSimulation.Drawn drawn) {
        return funding(simulation, () -> drawn);
    }

    /** The household's 2026 in step with the simulation, its draws so far as {@code drawn} gives them. */
    private static LockstepFunding funding(CorporateSimulation simulation, Supplier<AccountSimulation.Drawn> drawn) {
        return funding(simulation, drawn, new DrawLimits());
    }

    /** The same, its draws' limits {@code limits}. */
    private static LockstepFunding funding(
            CorporateSimulation simulation, Supplier<AccountSimulation.Drawn> drawn, DrawLimits limits) {
        return funding(simulation, drawn, limits, List.of());
    }

    /** The same, the plan's base flows of every year {@code baseFlows}. */
    private static LockstepFunding funding(
            CorporateSimulation simulation,
            Supplier<AccountSimulation.Drawn> drawn,
            DrawLimits limits,
            List<CorporateFlow.Scheduled> baseFlows) {
        var funding = new LockstepFunding(
                simulation,
                baseFlows,
                List.of(),
                List.of(),
                limits,
                Map.of(HOLDCO, Money.ZERO),
                TrustPaying.NONE,
                TrustPayoutsToCorporations.NONE,
                FreezeRedemptions.NONE);
        funding.startYear(Year.of(2026), Map.of());
        funding.drawnSoFar(drawn);
        return funding;
    }

    private LockstepFunding funding(DividendSplit split) {
        var funding = new LockstepFunding(
                mock(CorporateSimulation.class),
                List.of(),
                List.of(),
                List.of(),
                new DrawLimits(),
                Map.of(OPCO, Money.ZERO, HOLDCO, Money.ZERO),
                TrustPaying.NONE,
                halfToHoldCo,
                FreezeRedemptions.NONE);
        funding.startYear(Year.of(2026), Map.of());
        funding.drawnSoFar(() -> AccountSimulation.Drawn.builder()
                .dividends(Map.of(OPCO, split))
                .dividendsByDate(Map.of())
                .loanRepayments(List.of())
                .build());
        return funding;
    }

    /** The $40,000 draw, half to the trust; typed on its day where {@code perDay}, else only as the year's. */
    private static DividendSplit split(boolean perDay) {
        var nonEligible = Dividends.of(DividendType.NON_ELIGIBLE, Money.of(40_000));
        var segment = DividendSplit.Segment.builder()
                .taxYear(TAX_YEAR)
                .dividends(nonEligible)
                .toOthers(List.of(toTrust(DRAWN, Money.of(20_000))));
        return DividendSplit.builder()
                .dividends(nonEligible)
                .byPerson(Map.of())
                .received(Map.of())
                .segments(List.of(
                        (perDay ? segment.typesByDate(new TreeMap<>(Map.of(DRAWN, nonEligible))) : segment).build()))
                .build();
    }

    private static DividendSplit.ToHolder toTrust(LocalDate date, Money nonEligible) {
        return DividendSplit.ToHolder.builder()
                .holderId(TRUST)
                .shareClassId(ShareClassId.of("common"))
                .date(date)
                .dividends(Dividends.of(DividendType.NON_ELIGIBLE, nonEligible))
                .build();
    }

    private static Money half(TrustReceipt receipt) {
        return receipt.amount().dividedBy(2).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    private static List<CorporateFlow> fromTrusts(List<CorporateFlow.Scheduled> flows) {
        return flows.stream()
                .filter(f -> f instanceof CorporateFlow.FromTrust)
                .map(CorporateFlow.class::cast)
                .toList();
    }
}
