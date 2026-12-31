package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.funding.DividendCapacity;
import com.jagsits.financial.planning.funding.DividendReceived;
import com.jagsits.financial.planning.funding.Retyped;
import com.jagsits.financial.planning.household.funding.CorporateFunding;
import com.jagsits.financial.planning.household.funding.CorporateSource;
import com.jagsits.financial.planning.household.funding.DividendSplit;
import com.jagsits.financial.planning.household.funding.FundingClass;
import com.jagsits.financial.planning.household.funding.RedemptionSplit;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.trust.TrustSlip;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The household's books of the corporations' funding dividends in a year: the tiers they're paid by, the pools'
 * typing and the trusts' payouts; and the year's split of them, read from all three.
 */
final class DividendLedger {

    private final Year year;
    /**
     * The household's year's last day, which its year's split asks a corporation's capacity on: its taxation year
     * holding it.
     */
    private final LocalDate lastDay;

    private final CorporateFunding funding;
    /** The household's year's first day. */
    private final LocalDate firstDay;
    /** corporationId → its taxation years and capacities the year's split reads (wholeYear, asked). */
    private final Map<CorporationId, List<AskedOf>> askedOf = new HashMap<>();

    private final Timeline timeline;
    private final BookedFlows booked;
    /** The pools' typing: each dividend typed when it's paid, and retyped. */
    private final DividendTyping typing;
    /** The trusts' payouts to the household, booked and tried. */
    private final TrustPayoutBook trusts;
    /** The draws and top-ups, as they're paid. */
    private final FundingTiers tiers;

    DividendLedger(
            Year year,
            CorporateFunding funding,
            Timeline timeline,
            LifeEvents events,
            Function<Taxpayer, Money> incomeSoFar,
            Function<Taxpayer, Optional<Money>> capRoom,
            BookedFlows booked,
            AccountId cashFlowAccountId,
            YearEndTax tax,
            EarlierDraws earlier,
            Set<PersonId> dependantIds,
            Function<PersonId, AccountId> cashAccountIdOf) {
        this.year = year;
        this.lastDay = Years.lastDay(year);
        this.firstDay = year.atDay(1);
        this.funding = funding;
        this.timeline = timeline;
        this.booked = booked;
        this.typing = new DividendTyping(funding, earlier);
        this.trusts = new TrustPayoutBook(year, lastDay, funding, booked, cashFlowAccountId, tax, typing);
        this.tiers = new FundingTiers(
                year,
                funding,
                timeline,
                events,
                incomeSoFar,
                capRoom,
                booked,
                typing,
                trusts,
                earlier,
                dependantIds,
                cashAccountIdOf);
    }

    /**
     * What the year drew on the corporations' taxation years open past its last day (DividendTyping.openPast), which
     * the next year's books start from: its ledger's {@code earlier}.
     */
    EarlierDraws drawnOnOpenYears() {
        return typing.openPast(lastDay, booked);
    }

    /** The draws and top-ups (DividendSource). */
    FundingTiers tiers() {
        return tiers;
    }

    /**
     * Retypes the corporation's capital dividends past its CDA (DividendTyping.retype); whether that settled payments
     * on its redeeming freeze again.
     */
    boolean retype(CorporationId corporationId, List<Retyped> parts) {
        return typing.retype(corporationId, parts);
    }

    /**
     * The year's payments on the corporation's redeeming freeze settled again once a retype of the year before settled
     * that year's (DividendTyping.resettleAfterTheYearBefore).
     */
    void resettleAfterTheYearBefore(CorporationId corporationId) {
        typing.resettleAfterTheYearBefore(corporationId);
    }

    /** Books what the trust pays the household through the day (TrustPayoutBook.rebook). */
    Map<PersonId, Money> rebook(TrustId trustId, LocalDate date) {
        return trusts.rebook(trustId, date);
    }

    /** Books what every trust the ledger books for pays out through the day (TrustPayoutBook.rebookAll). */
    Map<PersonId, Money> rebookAll(LocalDate date) {
        return trusts.rebookAll(date);
    }

    /** Checks what's booked of the trusts' payouts is their T3s' (TrustPayoutBook.checkTrustsPaid). */
    void checkTrustsPaid(LocalDate date) {
        trusts.checkTrustsPaid(date);
    }

    /** The slip a dependant's own payouts are on (TrustPayoutBook.findDependantsSlip). */
    Optional<YearIncome.SlipPaid> findDependantsSlip(TrustSlip slip) {
        return trusts.findDependantsSlip(slip);
    }

    /**
     * This year's corporate dividends by type, each as typed when it was paid (othersTyped, topUpsTyped); by person,
     * the types of the dividends each was paid.
     */
    DividendSplit split(CorporateSource source) {
        var corporationId = source.corporationId();
        return split(
                source,
                booked.dividendsPaid(corporationId),
                booked.topUpDividendsPaid(corporationId),
                typing.topUps(corporationId));
    }

    /**
     * The year's {@link #split} as its report gives it, with each taxpayer's dividends of each day as typed (receipts):
     * the draws', then the top-ups', in the order a retype takes them (retype).
     */
    DividendSplit yearSplit(CorporateSource source) {
        var corporationId = source.corporationId();
        var receipts = new ArrayList<DividendReceived>();
        typing.others(corporationId).receipts(corporationId, receipts);
        typing.topUps(corporationId).receipts(corporationId, receipts);
        var base = split(source);
        if (base.receipts().isEmpty()) {
            return base.toBuilder().receipts(receipts).build();
        }
        var combined = new ArrayList<DividendReceived>(base.receipts().size() + receipts.size());
        combined.addAll(base.receipts());
        combined.addAll(receipts);
        return base.toBuilder().receipts(combined).build();
    }

    /**
     * Each taxpayer's dividends from the corporation of each day of its taxation year, as typed, in the order {@link
     * #yearSplit} gives them: the receipts of its segment.
     */
    List<DividendReceived> receivedIn(CorporationId corporationId, TaxYear taxYear) {
        var receipts = new ArrayList<DividendReceived>();
        typing.others(corporationId).receipts(corporationId, receipts);
        typing.topUps(corporationId).receipts(corporationId, receipts);
        receipts.removeIf(r -> !taxYear.contains(r.date()));
        return receipts;
    }

    /**
     * As though a top-up of {@code extra} were paid to the person too, typed after every dividend before it: the trial's
     * gross as it's tried, the class's other holders' parts as fill pays them (FundingTiers.TopUpOnClass).
     */
    DividendSplit splitWith(CorporateSource source, PersonId personId, Money extra, LocalDate date) {
        var corporationId = source.corporationId();
        var byPerson = new LinkedHashMap<>(booked.dividendsPaid(corporationId));
        var topUps = new LinkedHashMap<>(booked.topUpDividendsPaid(corporationId));
        var fundingClass =
                source.classes().any() ? source.classes().of(personId, date) : Optional.<FundingClass>empty();
        var capitalReturned = new LinkedHashMap<PersonId, Money>();
        var shareGains = new LinkedHashMap<>(typing.gainsRetyped(corporationId));
        boolean corpRedeeming = funding.freezeRedemptions().isRedeeming(corporationId, date);
        if (fundingClass.isEmpty()) {
            var quote = !source.classes().any() && corpRedeeming
                    ? funding.freezeRedemptions().quote(corporationId, personId, extra, date)
                    : RedemptionSplit.ordinary(extra);
            Money extraDiv = quote.totalDividend();
            var extraTyped = typing.trialTopUp(corporationId, date, extraDiv);
            var quoted = quote.typed(extraTyped);
            if (extraDiv.isPositive()) {
                byPerson.merge(personId, extraDiv, (a, b) -> a.plus(b).isZero() ? null : a.plus(b));
                topUps.merge(personId, extraDiv, (a, b) -> a.plus(b).isZero() ? null : a.plus(b));
            }
            if (quoted.paidUpCapitalReturned().isPositive()) {
                capitalReturned.put(personId, quoted.paidUpCapitalReturned());
            }
            if (!quoted.shareGainOrLoss().isZero()) {
                shareGains.merge(personId, quoted.shareGainOrLoss(), Money::plus);
            }
            var typed = typing.topUps(corporationId);
            return split(source, byPerson, topUps, typed.withTo(personId, date, extraTyped)).toBuilder()
                    .capitalReturned(capitalReturned)
                    .shareGains(shareGains)
                    .build();
        }
        var c = fundingClass.get();
        Map<PersonId, Money> divParts;
        Map<PartyId, Dividends> classTypedSplit;
        if (c.frozen() && corpRedeeming) {
            Money declaredCash = c.declared(c.toTaxpayersPaying(personId, extra));
            var payment = tiers.classPayment(
                    c,
                    corporationId,
                    declaredCash,
                    date,
                    false,
                    declared -> typing.trialTopUp(corporationId, date, declared));
            divParts = payment.taxpayersDividends();
            classTypedSplit = payment.typedSplit();
            payment.redemptions().forEach((holder, s) -> {
                if (s.paidUpCapitalReturned().isPositive()) {
                    capitalReturned.put(holder, s.paidUpCapitalReturned());
                }
                if (!s.shareGainOrLoss().isZero()) {
                    shareGains.merge(holder, s.shareGainOrLoss(), Money::plus);
                }
            });
        } else {
            var onClass = FundingTiers.TopUpOnClass.of(
                    c, personId, extra, declared -> typing.trialTopUp(corporationId, date, declared));
            divParts = onClass.parts();
            classTypedSplit = onClass.split();
        }
        divParts.forEach((holder, part) -> {
            if (part.isPositive()) {
                byPerson.merge(holder, part, (a, b) -> a.plus(b).isZero() ? null : a.plus(b));
                topUps.merge(holder, part, (a, b) -> a.plus(b).isZero() ? null : a.plus(b));
            }
        });
        var typed = typing.topUps(corporationId);
        var declared = split(source, byPerson, topUps, typed.withOnClass(c, date, classTypedSplit));
        var receivedOn = new ArrayList<>(declared.receivedOnClasses());
        TypedDividends.receivedOn(c, date, classTypedSplit, receivedOn);
        var splitBuilder = declared.toBuilder()
                .receivedOnClasses(receivedOn)
                .capitalReturned(capitalReturned)
                .shareGains(shareGains);
        if (!c.heldByTrusts()) {
            return splitBuilder.build();
        }
        var payouts = trusts.trialPayouts(DividendTrial.topUp(corporationId, date, c, classTypedSplit));
        return splitBuilder
                .splitThroughTrusts(payouts.split())
                .throughTrustsWith(payouts.income())
                .build();
    }

    /**
     * The same persons in the plan's order of people (those it doesn't list last, in the order they were first paid),
     * not the order the dividends happened to be booked in: a cent of the year's types goes to the first listed on a
     * tie ({@link #sharedByType}).
     */
    private Map<PersonId, Money> inPlanOrder(Map<PersonId, Money> paid) {
        var ordered = new LinkedHashMap<PersonId, Money>();
        for (var person : timeline.people()) {
            Money amount = paid.get(person.getId());
            if (amount != null) {
                ordered.put(person.getId(), amount);
            }
        }
        paid.forEach(ordered::putIfAbsent);
        return ordered;
    }

    private static Map<PersonId, Money> others(Map<PersonId, Money> byPerson, Map<PersonId, Money> topUps) {
        var others = new LinkedHashMap<PersonId, Money>();
        byPerson.forEach((id, amount) -> {
            Money rest = amount.minus(topUps.getOrDefault(id, Money.ZERO));
            if (!rest.isZero()) {
                others.put(id, rest);
            }
        });
        return others;
    }

    /**
     * Each person's dividends of the types of those they were paid (typesReceived); the other holders' parts
     * (toOthers) of the draws as booked and of the top-ups as typed, a trial's with them (s. 74.4(2)(g) reads a
     * designated person's), and each taxpayer's part of each class's (receivedOnClasses) as booked. In segments, one for
     * each of the corporation's taxation years the household's year holds dividends in (inSegments); one, the year's
     * whole, where its taxation year holding the household's last day holds every day of it.
     *
     * @param byPerson    personId → dividends paid them this year
     * @param topUps      the part of it that topped them up
     * @param topUpsTyped the top-ups as typed
     */
    private DividendSplit split(
            CorporateSource source,
            Map<PersonId, Money> byPerson,
            Map<PersonId, Money> topUps,
            TypedDividends topUpsTyped) {
        var corporationId = source.corporationId();
        var whole = wholeYear(corporationId);
        var drawsTyped = typing.others(corporationId);
        var received = new LinkedHashMap<PersonId, Dividends>();
        var tosiFree = source.tosiFree();
        boolean datedTosi = tosiFree.hasPartsIn(year);
        Map<PersonId, Dividends> splitReceived = datedTosi ? new LinkedHashMap<>() : Map.of();
        var totals = new SegmentTotals(received, datedTosi ? tosiFree : null, splitReceived);
        DividendSplit.Segment segment;
        Dividends paid;
        if (whole != null) {
            segment = segment(whole, drawsTyped, topUpsTyped, others(byPerson, topUps), topUps, totals);
            paid = segment.dividends();
        } else {
            var segments = inSegments(corporationId, byPerson, topUps, drawsTyped, topUpsTyped, totals);
            paid = segments.getFirst().dividends();
            for (int i = 1; i < segments.size(); i++) {
                paid = paid.plus(segments.get(i).dividends());
            }
            if (!datedTosi) {
                splitReceived = splitWhenConstant(received, tosiFree);
            }
            return splitOf(corporationId, byPerson, received, splitReceived, paid, segments);
        }
        if (!datedTosi) {
            splitReceived = splitWhenConstant(received, tosiFree);
        }
        return splitOf(corporationId, byPerson, received, splitReceived, paid, List.of(segment));
    }

    private Map<PersonId, Dividends> splitWhenConstant(Map<PersonId, Dividends> received, TosiFree tosiFree) {
        if (received.isEmpty()) {
            return Map.of();
        }
        Map<PersonId, Dividends> split = Map.of();
        for (var entry : received.entrySet()) {
            if (!tosiFree.isFree(entry.getKey(), lastDay)) {
                if (split.isEmpty()) {
                    split = new LinkedHashMap<>();
                }
                split.put(entry.getKey(), entry.getValue());
            }
        }
        return split;
    }

    private DividendSplit splitOf(
            CorporationId corporationId,
            Map<PersonId, Money> byPerson,
            Map<PersonId, Dividends> received,
            Map<PersonId, Dividends> splitReceived,
            Dividends paid,
            List<DividendSplit.Segment> segments) {
        var receivedOn = new ArrayList<DividendSplit.ReceivedOn>();
        typing.others(corporationId).receivedOn(receivedOn);
        typing.topUps(corporationId).receivedOn(receivedOn);
        return DividendSplit.builder()
                .dividends(paid)
                .segments(segments)
                .byPerson(byPerson)
                .received(received)
                .splitReceived(splitReceived)
                .receivedOnClasses(receivedOn)
                .splitThroughTrusts(trusts.splitThroughTrusts(corporationId))
                .shareGains(typing.gainsRetyped(corporationId))
                .build();
    }

    /**
     * The segments of a corporation whose taxation years end within the household's year, in date order: one for each
     * of its taxation years holding a day a dividend was typed on, of the dividends typed in its days, each person's
     * cash of them as booked in its days (a trial's extra, {@code byPerson} beyond what's booked, in the last); none
     * typed, one of nothing, for its year holding the household's last day. Each is worked out of its own days alone
     * (its capacity asked on its first day, as its year ran), so a later day moves none of an earlier year's: the
     * segment closed with its year (LockstepFunding) stays as it was closed.
     */
    private List<DividendSplit.Segment> inSegments(
            CorporationId corporationId,
            Map<PersonId, Money> byPerson,
            Map<PersonId, Money> topUps,
            TypedDividends drawsTyped,
            TypedDividends topUpsTyped,
            SegmentTotals totals) {
        var days = new TreeSet<LocalDate>();
        drawsTyped.days(days);
        topUpsTyped.days(days);
        var segments = new ArrayList<DividendSplit.Segment>();
        if (days.isEmpty()) {
            segments.add(DividendSplit.Segment.builder()
                    .taxYear(asked(corporationId, lastDay, false).taxYear)
                    .dividends(Dividends.NONE)
                    .build());
            return segments;
        }
        var bookedAll = booked.dividendsPaid(corporationId);
        var bookedTopUps = booked.topUpDividendsPaid(corporationId);
        LocalDate day = days.first();
        while (day != null) {
            var asked = asked(corporationId, day, true);
            var taxYear = asked.taxYear;
            var next = days.higher(taxYear.end());
            var all = new LinkedHashMap<PersonId, Money>();
            var fills = new LinkedHashMap<PersonId, Money>();
            booked.dividendsPaidWithin(corporationId, taxYear.start(), taxYear.end(), all, fills);
            if (next == null) {
                // A trial's extra: what's tried beyond what's booked, on the household's day, in the last.
                byPerson.forEach((person, amount) -> all.merge(
                        person,
                        amount.minus(bookedAll.getOrDefault(person, Money.ZERO)),
                        (a, b) -> a.plus(b).isZero() ? null : a.plus(b)));
                topUps.forEach((person, amount) -> fills.merge(
                        person,
                        amount.minus(bookedTopUps.getOrDefault(person, Money.ZERO)),
                        (a, b) -> a.plus(b).isZero() ? null : a.plus(b)));
                all.values().removeIf(Money::isZero);
                fills.values().removeIf(Money::isZero);
            }
            segments.add(segment(
                    asked,
                    drawsTyped.within(taxYear.start(), taxYear.end()),
                    topUpsTyped.within(taxYear.start(), taxYear.end()),
                    others(all, fills),
                    fills,
                    totals));
            day = next;
        }
        return segments;
    }

    /**
     * One taxation year's segment of the dividends typed in its days ({@code drawsTyped}, {@code topUpsTyped}), each
     * person's cash of them {@code draws} and {@code topUps}: their types shared at the cent (shared), its capital by
     * day, its s. 185.1(2) election (each day's, as its capacity reads it) and the other holders' parts.
     */
    private DividendSplit.Segment segment(
            AskedOf asked,
            TypedDividends drawsTyped,
            TypedDividends topUpsTyped,
            Map<PersonId, Money> draws,
            Map<PersonId, Money> topUps,
            SegmentTotals totals) {
        var taxYear = asked.taxYear;
        var capacity = requireNonNull(asked.capacity);
        var drawsByDate = new TreeMap<LocalDate, Dividends>();
        var drawsReceived = TypedDividends.typesReceived(drawsTyped, drawsByDate);
        var typesByDate = new TreeMap<LocalDate, Dividends>(drawsByDate);
        var capitalOn = new TreeMap<LocalDate, Money>();
        typesByDate.forEach((day, types) -> {
            if (types.capital().isPositive()) {
                capitalOn.put(day, types.capital());
            }
        });
        var capitalByDate = new TreeMap<LocalDate, Money>();
        atTheCent(capitalOn, capitalByDate);
        var topUpsByDate = new TreeMap<LocalDate, Dividends>();
        var topUpsReceived = TypedDividends.typesReceived(topUpsTyped, topUpsByDate);
        topUpsByDate.forEach((day, types) -> typesByDate.merge(day, types, Dividends::plus));
        boolean separate = totals.datedTosi != null && !totals.received.isEmpty();
        Map<PersonId, Dividends> segReceived = separate ? new LinkedHashMap<>() : totals.received;
        var paid = shared(inPlanOrder(draws), drawsReceived, drawsByDate, capacity, segReceived)
                .plus(shared(inPlanOrder(topUps), topUpsReceived, topUpsByDate, capacity, segReceived));
        if (separate) {
            segReceived.forEach((person, part) -> totals.received.merge(person, part, Dividends::plus));
        }
        if (totals.datedTosi != null) {
            addSplitReceived(totals.datedTosi, capacity, drawsTyped, topUpsTyped, segReceived, totals.splitReceived);
        }
        return DividendSplit.Segment.builder()
                .taxYear(taxYear)
                .dividends(paid)
                .elected(capacity.electedOf(drawsByDate)
                        .plus(capacity.electedOf(topUpsByDate))
                        .min(paid.nonEligible()))
                .capitalByDate(asPaid(capitalByDate, paid.capital()))
                .typesByDate(typesByDate)
                .toOthers(TypedDividends.toOthers(capacity, drawsTyped, topUpsTyped))
                .build();
    }

    private static void addSplitReceived(
            TosiFree tosiFree,
            DividendCapacity capacity,
            TypedDividends drawsTyped,
            TypedDividends topUpsTyped,
            Map<PersonId, Dividends> segReceived,
            Map<PersonId, Dividends> splitReceived) {
        if (segReceived.isEmpty()) {
            return;
        }
        var onSplitDays = new LinkedHashMap<PersonId, Dividends>();
        var hasFreeDay = new HashSet<PersonId>();
        var hasSplitDay = new HashSet<PersonId>();
        TypedDividends.splitByDate(drawsTyped, tosiFree, capacity, onSplitDays, hasFreeDay, hasSplitDay);
        TypedDividends.splitByDate(topUpsTyped, tosiFree, capacity, onSplitDays, hasFreeDay, hasSplitDay);
        segReceived.forEach((person, part) -> {
            if (!hasSplitDay.contains(person)) {
                return;
            }
            if (!hasFreeDay.contains(person)) {
                splitReceived.merge(person, part, Dividends::plus);
                return;
            }
            var splitPart = onSplitDays.getOrDefault(person, Dividends.NONE);
            var clamped = Dividends.builder()
                    .capital(splitPart.capital().min(part.capital()))
                    .eligible(splitPart.eligible().min(part.eligible()))
                    .nonEligible(splitPart.nonEligible().min(part.nonEligible()))
                    .build();
            if (clamped.total().isPositive()) {
                splitReceived.merge(person, clamped, Dividends::plus);
            }
        });
    }

    /**
     * The corporation's taxation year holding the household's year's last day and its capacity where that year holds
     * every day of the household's (or ends on its last: a first year begun in it), asked of the funding the first time
     * the year's split is made, while the year runs; none where its years end within the household's (inSegments). The
     * split made again once the next year runs (a retype of a dividend of this year,
     * AccountPlan.retypesReachTheYearBefore) reads what this year was given.
     */
    private @Nullable AskedOf wholeYear(CorporationId corporationId) {
        var asked = askedOf.get(corporationId);
        if (asked == null) {
            asked = new ArrayList<>(1);
            askedOf.put(corporationId, asked);
            var taxYear = funding.taxYearOf(corporationId, lastDay);
            if (!taxYear.start().isAfter(firstDay) || taxYear.end().equals(lastDay)) {
                asked.add(new AskedOf(taxYear, funding.capacity(corporationId, lastDay), true));
            }
        }
        return !asked.isEmpty() && asked.getFirst().whole ? asked.getFirst() : null;
    }

    /**
     * The corporation's taxation year holding the day and its capacity (where {@code withCapacity}), each asked of the
     * funding the first time, on the day: the year's first day a dividend was typed on, while it runs.
     */
    private AskedOf asked(CorporationId corporationId, LocalDate day, boolean withCapacity) {
        var asked = askedOf.computeIfAbsent(corporationId, _ -> new ArrayList<>(2));
        for (int i = 0; i < asked.size(); i++) {
            var a = asked.get(i);
            if (a.taxYear.contains(day)) {
                if (withCapacity && a.capacity == null) {
                    a.capacity = funding.capacity(corporationId, day);
                }
                return a;
            }
        }
        var a = new AskedOf(
                funding.taxYearOf(corporationId, day),
                withCapacity ? funding.capacity(corporationId, day) : null,
                false);
        asked.add(a);
        return a;
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class SegmentTotals {
        private final Map<PersonId, Dividends> received;
        private final @Nullable TosiFree datedTosi;
        private final Map<PersonId, Dividends> splitReceived;
    }

    /** A corporation's taxation year and its capacity, as the household's year asked them. */
    @AllArgsConstructor
    private static final class AskedOf {
        private final TaxYear taxYear;
        private @Nullable DividendCapacity capacity;
        /** Whether it holds the household's whole year (wholeYear). */
        private final boolean whole;
    }

    /**
     * Each person's part of the types, at the cent: the capital and eligible dividends of them all to the cent, each
     * shared by what each was paid of it (their part of that type of their own dividends: {@link #sharedByType}), the
     * rest of what each was paid non-eligible (none negative: a shortfall from the eligible, then the capital). Returns
     * the types shared, their sum.
     *
     * @param types personId → the types of what they were paid (typesReceived), before the year's election
     * @param byDay day → the household's of them that day, which the election is of
     */
    private static Dividends shared(
            Map<PersonId, Money> paid,
            Map<PersonId, Dividends> types,
            SortedMap<LocalDate, Dividends> byDay,
            DividendCapacity capacity,
            Map<PersonId, Dividends> received) {
        var byType = capacity.elected(byDay);
        Money total = byType.total();
        if (!total.isPositive() || paid.isEmpty()) {
            return Dividends.NONE;
        }
        Money whole = Money.sum(paid.values());
        var mix = TypedDividends.atTheCent(Dividends.builder()
                .capital(byType.capital().proRata(whole, total).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .eligible(byType.eligible().proRata(whole, total).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .nonEligible(byType.nonEligible().proRata(whole, total).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .build());
        var capitalWeights = new LinkedHashMap<PersonId, Ratio>();
        var eligibleWeights = new LinkedHashMap<PersonId, Ratio>();
        paid.forEach((person, amount) -> {
            var own = types.getOrDefault(person, Dividends.NONE);
            capitalWeights.put(person, ofType(amount, own.capital(), own.total()));
            eligibleWeights.put(person, ofType(amount, own.eligible(), own.total()));
        });
        var capital = sharedByType(mix.capital(), capitalWeights);
        var eligible = sharedByType(mix.eligible(), eligibleWeights);
        var sum = Dividends.NONE;
        for (var entry : paid.entrySet()) {
            Money amount = entry.getValue();
            Money c = getRequired(capital, entry.getKey());
            Money e = getRequired(eligible, entry.getKey());
            Money over = c.plus(e).minus(amount).atLeastZero();
            Money fromEligible = over.min(e);
            e = e.minus(fromEligible);
            c = c.minus(over.minus(fromEligible));
            var part = Dividends.builder()
                    .capital(c)
                    .eligible(e)
                    .nonEligible(amount.minus(c).minus(e))
                    .build();
            received.merge(entry.getKey(), part, Dividends::plus);
            sum = sum.plus(part);
        }
        return sum;
    }

    /**
     * A type's amount among the persons paid by what each was paid of it, exact, at the cent by the largest remainder,
     * a tie to the person paid more of it, then the first listed. Some weight is always positive where there's a cent of the type: each holder's
     * payment is the sum of its parts of each dividend's kinds (FundingClass.split), so whoever was typed a cent of
     * it was paid that cent.
     */
    private static Map<PersonId, Money> sharedByType(Money amount, Map<PersonId, Ratio> weights) {
        if (amount.isPositive() && weights.values().stream().allMatch(w -> w.signum() == 0)) {
            throw new IllegalStateException(
                    "No one paid was paid any of a type of " + amount + ": a holder's payment is its parts' sum");
        }
        return amount.sharedAmongByRatios(weights);
    }

    /** What {@code paid} has of the type, in dollars, exact: by the type's share of what was paid of every type. */
    private static Ratio ofType(Money paid, Money ofType, Money ofAll) {
        return ofAll.isPositive() ? Ratio.inDollars(paid).times(Ratio.of(ofType, ofAll)) : Ratio.ZERO;
    }

    /**
     * The capital dividends by day as the holders were paid them: where sharing among them at the cent took a cent of
     * capital from one ({@code shared}'s over), the days give it up from the last back, so each day's stays within what
     * the CDA allowed that day (s. 83(2)) and the days add up to the capital paid.
     */
    private static SortedMap<LocalDate, Money> asPaid(NavigableMap<LocalDate, Money> byDay, Money paid) {
        Money over = Money.sum(byDay.values()).minus(paid);
        if (!over.isPositive()) {
            return byDay;
        }
        var trimmed = new TreeMap<>(byDay);
        for (var day : byDay.descendingMap().entrySet()) {
            Money less = over.min(day.getValue());
            over = over.minus(less);
            Money left = day.getValue().minus(less);
            if (left.isPositive()) {
                trimmed.put(day.getKey(), left);
            } else {
                trimmed.remove(day.getKey());
            }
            if (!over.isPositive()) {
                break;
            }
        }
        return trimmed;
    }

    /** Each day's to the cent, rounded as they add up. */
    private static void atTheCent(SortedMap<LocalDate, Money> byDay, SortedMap<LocalDate, Money> rounded) {
        Money sum = Money.ZERO;
        Money roundedSum = Money.ZERO;
        for (var day : byDay.entrySet()) {
            sum = sum.plus(day.getValue());
            Money next = sum;
            Money amount = next.minus(roundedSum);
            roundedSum = next;
            if (amount.isPositive()) {
                rounded.put(day.getKey(), amount);
            }
        }
    }
}
