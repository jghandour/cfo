package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CdaDay;
import com.jagsits.financial.planning.flow.TaxCharacter;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * A corporation's year in its capital dividend account by day, for the corporate tax calculator to test each capital
 * dividend on the day it became payable (ITA s. 83(2)(a); its {@code capitalDividendAccountDays}): the day's gains,
 * capital dividends received and capital dividends paid. A loss deemed nil (s. 40(3.4)(a)) counts as none from its
 * sale's day, one realized later (s. 40(3.4)(b)) from the day it's realized. Kept for the year's return to be tested
 * again when a superficial loss is found in the 30 days after its year end. The life insurance proceeds go by policy,
 * each on its day ({@code lifeInsurance}).
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class CapitalDividendAccountDays {

    private final SortedMap<LocalDate, CdaDay> days;

    /**
     * @param lossesDenied its losses deemed nil, net of those realized, by day ({@code PropertyTrades.Denied.byDay})
     * @param gainsBeforeStart its capital gains in its start year before the plan's start, as its slips have them, by
     *     day
     */
    static CapitalDividendAccountDays of(
            CorporationId id,
            List<CorporateFlow> booked,
            List<CorporateFlow> received,
            SortedMap<LocalDate, Money> lossesDenied,
            SortedMap<LocalDate, Money> gainsBeforeStart) {
        var days = new TreeMap<LocalDate, CdaDay>();
        for (var flow : booked) {
            if (id.equals(flow.corporationId())) {
                addOwn(days, flow);
            }
        }
        return of(days, received, lossesDenied, gainsBeforeStart);
    }

    /**
     * As {@link #of(CorporationId, List, List, SortedMap, SortedMap)}, its own booked flows' days already worked out
     * ({@link #addOwn}, as CorporateBookedFlows keeps them).
     */
    static CapitalDividendAccountDays of(
            SortedMap<LocalDate, CdaDay> ownDays,
            List<CorporateFlow> received,
            SortedMap<LocalDate, Money> lossesDenied,
            SortedMap<LocalDate, Money> gainsBeforeStart) {
        if (received.isEmpty() && lossesDenied.isEmpty() && gainsBeforeStart.isEmpty()) {
            return new CapitalDividendAccountDays(ownDays);
        }
        var days = new TreeMap<>(ownDays);
        for (int i = 0; i < received.size(); i++) {
            var f = received.get(i);
            if (f instanceof CorporateFlow.SharesDisposed && !f.amount().isZero()) {
                add(days, gains(f.date(), f.amount()));
            }
            if (f.character() == TaxCharacter.CAPITAL_DIVIDEND) {
                add(
                        days,
                        CdaDay.builder()
                                .date(f.date())
                                .capitalDividendsReceived(f.amount())
                                .build());
            }
        }
        if (!lossesDenied.isEmpty()) {
            lossesDenied.forEach((day, loss) -> add(days, gains(day, loss)));
        }
        if (!gainsBeforeStart.isEmpty()) {
            gainsBeforeStart.forEach((day, gain) -> add(days, gains(day, gain)));
        }
        return new CapitalDividendAccountDays(days);
    }

    /** Adds what one of the corporation's own booked flows makes of its day: a gain, or a capital dividend paid. */
    static void addOwn(Map<LocalDate, CdaDay> days, CorporateFlow flow) {
        switch (flow) {
            case CorporateFlow.RealizedGain g -> add(days, gains(g.date(), g.amount()));
            case CorporateFlow.RealEstateSaleGain g -> add(days, gains(g.date(), g.amount()));
            case CorporateFlow.GiftedSecuritiesGain g ->
                add(
                        days,
                        CdaDay.builder()
                                .date(g.date())
                                .giftedSecuritiesCapitalGains(g.amount())
                                .build());
            case CorporateFlow.InvestmentIncome i
            when i.character().isCapitalGain() -> add(days, gains(i.date(), i.gross()));
            // A trust's gains designated to it (s. 104(21)): "a distribution made ... by a trust to the corporation in
            // respect of capital gains of the trust" (s. 89(1) "capital dividend account" (a)(i.1)), as a slip's.
            case CorporateFlow.FromTrustInvestments f
            when f.character() == TaxCharacter.TRUST_CAPITAL_GAIN -> add(days, gains(f.date(), f.amount()));
            case CorporateFlow.Dividend d
            when d.type() == DividendType.CAPITAL ->
                add(
                        days,
                        CdaDay.builder()
                                .date(d.date())
                                .capitalDividendsPaid(d.amount())
                                .build());
            default -> {}
        }
    }

    /** A superficial loss found since: more losses deemed nil (or realized, negative). */
    CapitalDividendAccountDays withLossesDenied(SortedMap<LocalDate, Money> more) {
        if (more.isEmpty()) {
            return this;
        }
        var with = new TreeMap<>(days);
        more.forEach((day, loss) -> add(with, gains(day, loss)));
        return new CapitalDividendAccountDays(with);
    }

    /** A payer's close across year ends paid a different capital dividend on a day than the holder received (P3). */
    CapitalDividendAccountDays withCapitalDividendsReceived(SortedMap<LocalDate, Money> delta) {
        if (delta.isEmpty()) {
            return this;
        }
        var with = new TreeMap<>(days);
        delta.forEach((day, amount) -> add(
                with,
                CdaDay.builder().date(day).capitalDividendsReceived(amount).build()));
        return new CapitalDividendAccountDays(with);
    }

    /** The request's days, in order. */
    List<CdaDay> days() {
        return days.isEmpty() ? List.of() : List.copyOf(days.values());
    }

    /** The request's days on or before {@code day}, in order. */
    List<CdaDay> daysThrough(LocalDate day) {
        if (days.isEmpty()) {
            return List.of();
        }
        if (!days.lastKey().isAfter(day)) {
            return List.copyOf(days.values());
        }
        return List.copyOf(days.headMap(day.plusDays(1)).values());
    }

    /** What the calculator found past the account, by the day each dividend became payable. */
    static Map<LocalDate, Money> past(List<com.jagsits.financial.corporate.tax.ExcessCapitalDividend> excess) {
        var past = new TreeMap<LocalDate, Money>();
        excess.forEach(e -> past.merge(e.date(), e.amount(), Money::plus));
        return past;
    }

    private static CdaDay gains(LocalDate date, Money amount) {
        return CdaDay.builder().date(date).capitalGains(amount).build();
    }

    private static void add(Map<LocalDate, CdaDay> days, CdaDay day) {
        days.merge(
                day.getDate(),
                day,
                (a, b) -> a.toBuilder()
                        .capitalGains(a.getCapitalGains().plus(b.getCapitalGains()))
                        .giftedSecuritiesCapitalGains(
                                a.getGiftedSecuritiesCapitalGains().plus(b.getGiftedSecuritiesCapitalGains()))
                        .capitalDividendsReceived(
                                a.getCapitalDividendsReceived().plus(b.getCapitalDividendsReceived()))
                        .capitalDividendsPaid(a.getCapitalDividendsPaid().plus(b.getCapitalDividendsPaid()))
                        .build());
    }
}
