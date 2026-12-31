package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.ShareLoss;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.Units;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.ShareClassId;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A winding-up's payout class by class (s. 84(2): a dividend on the shares of each class, what the class is paid less
 * the paid-up capital it reduces, each holder's by its shares of the issued shares of the class outstanding), from the
 * request's classes of shares and shareholders. What the holders outside the request are paid is no one's here.
 */
@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
final class WoundUpClasses {
    private final List<CorporationId> holders;
    /** Each holder's as the request gives it. */
    private final Map<CorporationId, WindUpYear.Shareholder> shareholders;
    /** The classes with shares issued, in the request's order: a class with none is paid nothing and returns nothing. */
    private final List<Held> classes;
    /** Its paid-up capital, every class's. */
    private final Money statedCapital;
    /** The wind-up, for its parent and its shares immediately before, worked out once a payout reads them. */
    private final WindUpYear windUp;
    /**
     * Whether its parent is worked out: most of a calculation's wind-ups are asked only their paid-up capital returned.
     */
    private boolean parentFound;

    private @Nullable CorporationId parent;
    /** Its shares immediately before the winding-up, as s. 112(3.01)(a) reads them for the winding-up's dividends. */
    private @Nullable Shareholdings shares;

    /**
     * @param issued            its issued shares outstanding immediately before the winding-up
     * @param shares            each holder's shares of it
     * @param listed            each holder the request lists' shares of it, its shareholders' then its other
     *                          shareholders'
     * @param costBases         each holder's adjusted cost base of them
     * @param holdings          each holder's holdings of it, as the request gives them
     * @param remainingProperty whether its shares carry the right to the remaining property on dissolution
     */
    @Builder(toBuilder = true)
    private record Held(
            WindUpYear.ClassOfShares shareClass,
            Units issued,
            boolean remainingProperty,
            Map<CorporationId, BigDecimal> shares,
            Map<PartyId, BigDecimal> listed,
            Map<CorporationId, Money> costBases,
            Map<CorporationId, List<WindUpYear.Holding>> holdings) {

        Held {
            requireNonNull(shareClass);
            requireNonNull(issued);
            shares = Maps.copyOf(shares);
            listed = Maps.copyOf(listed);
            costBases = Maps.copyOf(costBases);
            holdings = Maps.copyOf(holdings);
        }

        /** The shares of it no one the request lists holds. */
        BigDecimal unlistedByAnyone() {
            return issued.value().subtract(listed.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        }

        @Nullable
        Money redemptionValue() {
            return shareClass.findRedemptionValue().orElse(null);
        }

        Money paidUpCapital() {
            return shareClass.getPaidUpCapital();
        }
    }

    static WoundUpClasses of(WindUpYear windUp) {
        return of(windUp, true);
    }

    /**
     * The paid-up capital {@code payout} returns ({@link #paidUpCapital}), from its classes alone: what each holder
     * holds isn't read.
     */
    static Money paidUpCapitalReturned(WindUpYear windUp, Money payout) {
        if (windUp.getShareClasses().isEmpty()) {
            return windUp.getPaidUpCapital();
        }
        boolean paidOutBeside = windUp.findParent().isPresent()
                && !windUp.isDistributedOnWindingUp()
                && !windUp.getSharesDistributed().isEmpty();
        return of(windUp, paidOutBeside).paidUpCapital(payout);
    }

    /**
     * The paid-up capital of {@code holder}'s shares on {@code windUp}, every class's, unrounded (s. 89(1) "paid-up
     * capital" (a): each class's over its issued shares).
     */
    static WorkingMoney paidUpCapitalOf(WindUpYear windUp, CorporationId holder) {
        return of(windUp).paidUpCapitalOf(holder);
    }

    private static WoundUpClasses of(WindUpYear windUp, boolean holdersShares) {
        var shareholders = new LinkedHashMap<CorporationId, WindUpYear.Shareholder>();
        for (var h : windUp.getShareholders()) {
            shareholders.putIfAbsent(h.getCorporationId(), h);
        }
        var shareClasses = windUp.getShareClasses();
        var classes = new ArrayList<Held>(shareClasses.size());
        for (var shareClass : shareClasses) {
            var classId = shareClass.getId();
            var shares = new LinkedHashMap<CorporationId, BigDecimal>();
            var costBases = new LinkedHashMap<CorporationId, Money>();
            var holdings = new LinkedHashMap<CorporationId, List<WindUpYear.Holding>>();
            if (holdersShares) {
                for (var h : windUp.getShareholders()) {
                    var corpId = h.getCorporationId();
                    for (var holding : h.getHoldings()) {
                        if (holding.getShareClassId().equals(classId)) {
                            shares.merge(corpId, holding.getShares(), BigDecimal::add);
                            costBases.merge(corpId, holding.getAdjustedCostBase(), Money::plus);
                            holdings.computeIfAbsent(corpId, _ -> new ArrayList<>())
                                    .add(holding);
                        }
                    }
                }
            }
            var listed = new LinkedHashMap<PartyId, BigDecimal>(shares);
            if (holdersShares) {
                for (var h : windUp.getOtherShareholders()) {
                    var holderId = h.getHolderId();
                    for (var holding : h.getHoldings()) {
                        if (holding.getShareClassId().equals(classId)) {
                            listed.merge(holderId, holding.getShares(), BigDecimal::add);
                        }
                    }
                }
            }
            BigDecimal issued = windUp.issuedShares(shareClass);
            if (issued.signum() > 0) {
                classes.add(Held.builder()
                        .remainingProperty(false)
                        .shareClass(shareClass)
                        .issued(Units.of(issued))
                        .shares(shares)
                        .listed(listed)
                        .costBases(costBases)
                        .holdings(holdings)
                        .build());
            }
        }
        if (!classes.isEmpty()) {
            var issued = new ArrayList<WindUpYear.ClassOfShares>(classes.size());
            for (var held : classes) {
                issued.add(held.shareClass());
            }
            for (int i = 0; i < classes.size(); i++) {
                var held = classes.get(i);
                classes.set(
                        i,
                        held.toBuilder()
                                .remainingProperty(windUp.holdsRemainingProperty(issued, held.shareClass()))
                                .build());
            }
        }
        Money statedCapital = windUp.paidUpCapitalOfEveryClass();
        return new WoundUpClasses(List.copyOf(shareholders.keySet()), shareholders, classes, statedCapital, windUp);
    }

    /** Whether its parent holds all its shares, no holder outside the request beside it. */
    boolean parentHoldsAll() {
        var parent = parent();
        return parent != null
                && unlisted().signum() == 0
                && classes.stream()
                        .allMatch(held -> held.shares().entrySet().stream()
                                .allMatch(h -> h.getKey().equals(parent)
                                        || h.getValue().signum() == 0));
    }

    /** The holder it winds up into under s. 88(1), as its shares give it; none: s. 84(2) applies. */
    @Nullable
    CorporationId parent() {
        if (!parentFound) {
            parent = ParentsOfTheWindUps.parent(windUp).orElse(null);
            parentFound = true;
        }
        return parent;
    }

    /**
     * Its shares as s. 186(4)(b) reads them ("more than 10% of the issued share capital (having full voting rights
     * under all circumstances) ... and shares ... having a fair market value of more than 10%"), and s. 186(2)'s
     * control: each class's issued shares and who holds them, in the request and outside it ({@link #shares}), with
     * each class's per-share value scaled by a common denominator so every {@link UnitPrice} is an exact integer
     * proportional to what {@code payout} pays its class over its issued shares (for {@link Connection#connected}'s
     * ratio comparison, not dollar units). Every class votes: the wind-up's classes carry no voting rights (its lines
     * are s. 84(2)'s), so a subsidiary whose classes don't all vote gives its {@code shareholdings}, which take their
     * place (docs/model/corporate-tax.md).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "186(4)", name = "Connected corporations")
    Shareholdings forConnection(Money payout) {
        var payouts = classPayouts(payout);
        var ratios = new LinkedHashMap<ShareClassId, Ratio>();
        BigInteger common = BigInteger.ONE;
        for (int k = 0; k < classes.size(); k++) {
            var held = classes.get(k);
            Ratio unit = held.issued().signum() == 0
                    ? Ratio.ZERO
                    : Ratio.inDollars(payouts.get(k))
                            .dividedBy(Ratio.of(held.issued().value()));
            ratios.put(held.shareClass().getId(), unit);
            common = common.divide(common.gcd(unit.denominator())).multiply(unit.denominator());
        }
        var perShare = new LinkedHashMap<ShareClassId, UnitPrice>();
        for (var entry : ratios.entrySet()) {
            Ratio unit = entry.getValue();
            perShare.put(
                    entry.getKey(),
                    UnitPrice.of(new BigDecimal(unit.numerator().multiply(common.divide(unit.denominator())))));
        }
        var shares = shares();
        return shares.toBuilder()
                .shareClasses(shares.getShareClasses().stream()
                        .map(k -> k.toBuilder()
                                .voting(true)
                                .fairMarketValuePerShare(perShare.getOrDefault(k.getId(), UnitPrice.ZERO))
                                .build())
                        .toList())
                .build();
    }

    /** Equal single-class voting shareholdings for a wind-up that lists shareholders without share classes. */
    static Shareholdings equalShareholdings(CorporationId payer, WindUpYear windUp) {
        var common = ShareClassId.of("common");
        var holders = windUp.getShareholders().stream()
                .map(WindUpYear.Shareholder::getCorporationId)
                .distinct()
                .toList();
        return Shareholdings.builder()
                .corporationId(payer)
                .shareClasses(List.of(ShareClass.builder()
                        .id(common)
                        .voting(true)
                        .fairMarketValuePerShare(UnitPrice.of(BigDecimal.ONE))
                        .issuedShares(BigDecimal.valueOf(holders.size()))
                        .build()))
                .shareholders(holders.stream()
                        .map(id -> Shareholding.builder()
                                .holderId(id)
                                .shareClassId(common)
                                .shares(BigDecimal.ONE)
                                .build())
                        .toList())
                .build();
    }

    private Shareholdings shares() {
        if (shares == null) {
            shares = ParentsOfTheWindUps.sharesImmediatelyBefore(windUp);
        }
        return shares;
    }

    /**
     * The paid-up capital it returns from what it pays out first: all the classes' where every share is paid and
     * returns alike, else each class's as far as its part of {@code payout} goes (s. 84(2): each class's excess over
     * the paid-up capital it reduces; a class paid nothing returns none), whoever the request lists holding them.
     */
    Money paidUpCapital(Money payout) {
        if (classes.isEmpty()) {
            return statedCapital;
        }
        if (paidOutBeside()) {
            var money = oneSplit(payout).classMoney();
            Money total = Money.ZERO;
            for (int k = 0; k < classes.size(); k++) {
                total = total.plus(money.get(k).atLeastZero().min(classes.get(k).paidUpCapital()));
            }
            return total;
        }
        if (alike()) {
            return classes.stream().map(Held::paidUpCapital).collect(Money.summing());
        }
        var byClass = classPayouts(payout);
        Money total = Money.ZERO;
        for (int k = 0; k < classes.size(); k++) {
            total = total.plus(byClass.get(k).min(classes.get(k).paidUpCapital()));
        }
        return total;
    }

    /**
     * Each shareholder's part of what it pays up, {@code returned} of it the paid-up capital and {@code dividends} the
     * rest: each class with a redemption value that value first, as far as the payout goes, the rest shared by the
     * other classes' shares alike (by every class's, with none left), each class's part among its issued shares, a
     * holder's by its shares of them, its paid-up capital returned first, as {@link #shareClasses} shares it among every
     * listed holder; with no shares issued, equally. The shares no one listed holds take their part, no one's here (it
     * stays in what's paid out). Each part is shared by the largest remainder (docs/model/conventions.md), those shares
     * losing every tie, so the parts with it add up to the payout, the paid-up capital returned and each kind of
     * dividend as the T5 slips write them.
     * With each one's gain or loss on its shares ({@link PayoutShare#gainOrLoss}).
     */
    List<WindUpPaidOut.Shareholder> shareholders(
            Money payout, Money returned, Dividends dividends, LocalDate windingUp, Rate smallHoldingThreshold) {
        return shareholders(payout, returned, dividends, windingUp, smallHoldingThreshold, Money.ZERO);
    }

    List<WindUpPaidOut.Shareholder> shareholders(
            Money payout,
            Money returned,
            Dividends dividends,
            LocalDate windingUp,
            Rate smallHoldingThreshold,
            Money policiesCost) {
        if (holders.isEmpty()) {
            return List.of();
        }
        var parts = paidOutBeside() ? moneyParts(payout) : classParts(payout);
        var paid = classes.isEmpty() ? payout.sharedAmong(equally()) : parts.paid();
        var back = classes.isEmpty() ? alikeReturned(paid, payout.minus(returned)) : parts.returned();
        var inKind = inKind(cashOf(payout));
        return new PayoutShare(parts, new ShareLosses(windingUp, smallHoldingThreshold))
                .shared(dividends, paid, back, inKind, policiesCost);
    }

    /**
     * Each shareholder's part of what it distributes on its winding-up into its parent (s. 88(1)), shared as {@link
     * #shareholders} shares a payout: no paid-up capital returned and no dividend (s. 84(2) doesn't apply, (d.1)). One
     * split for the money and the shares in kind (docs/model/corporate-tax.md, Conventions): each holder's part is its
     * part of the whole, the money ({@code payout}) and the shares' value, its money that less its shares'. The
     * parent's shares are disposed of for the greater of the lesser of their paid-up capital and the net cost amount
     * ((d)(i): all it has, here {@code payout}, money) and their cost base (s. 88(1)(b)), a gain only; the other holders'
     * for what they receive (s. 54), class by class, a loss less the dividends received on them before that count (s.
     * 112(3)(b), (3.01)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    List<WindUpPaidOut.Shareholder> distributed(Money payout, LocalDate windingUp, Rate smallHoldingThreshold) {
        if (holders.isEmpty()) {
            return List.of();
        }
        Money whole = payout.plus(windUp.sharesDistributedValue());
        var parts = classParts(whole);
        var paid = classes.isEmpty() ? whole.sharedAmong(equally()) : parts.paid();
        var inKind = inKind(payout);
        Money netCostAmount = payout.plus(windUp.sharesDistributedCostAmount());
        var shareholders = new ArrayList<WindUpPaidOut.Shareholder>();
        for (var h : holders) {
            boolean isParent = h.equals(parent());
            Money gain = isParent
                    ? parentsGain(h, netCostAmount)
                    : distributedGainOrLoss(h, getRequired(paid, h), parts, windingUp, smallHoldingThreshold);
            shareholders.add(WindUpPaidOut.Shareholder.builder()
                    .parent(isParent)
                    .corporationId(h)
                    .paidUpCapitalReturned(Money.ZERO)
                    .capitalDividend(Money.ZERO)
                    .eligibleDividend(Money.ZERO)
                    .nonEligibleDividend(Money.ZERO)
                    .sharesGainOrLoss(gain)
                    .lessDividendsReceived(
                            isParent
                                    ? null
                                    : lessDividendsReceived(
                                            gain, gainInFull(h, getRequired(paid, h), Money.ZERO, parts, true)))
                    .windUpDividendsExcluded(allExcluded(h, excludedPart(h, windingUp, smallHoldingThreshold)))
                    .sharesReceived(inKind.received().getOrDefault(h, List.of()))
                    .build());
        }
        return shareholders;
    }

    /**
     * The shares it distributes in kind ({@code windUp.sharesDistributed}) among its holders, shared as the cash is (one
     * split for cash and property, docs/model/corporate-tax.md): each holder's part of each distribution is its part of
     * the whole, {@code cash} paid out and the shares' value, as {@link #shareholders} shares a payout, every holder the
     * request lists weighed ({@link #listedParts}), at the cent by the largest remainder, the part no holder in the
     * request holds no one's here (with nothing to share, by the
     * holders' shares alike). The parent's part passes at its cost amount, its cost that plus the bump designated on it
     * (s. 88(1)(a)(iii), (c), (d)); every
     * other part at its fair market value (s. 69(5)(a), (b)), the wind-up's gain on it.
     *
     * @param received each holder's shares received, in the request's order
     * @param value    each holder's fair market value of them
     * @param gains    the wind-up's gain on each distribution's parts not its parent's, the holders' outside the
     *                 request among them: a row of Schedule 6 each
     */
    @Builder
    record InKind(
            Map<CorporationId, List<WindUpPaidOut.SharesReceived>> received,
            Map<CorporationId, Money> value,
            List<Money> gains) {

        static final InKind NONE = InKind.builder()
                .received(Map.of())
                .value(Map.of())
                .gains(List.of())
                .build();

        InKind {
            received = Maps.copyOf(received);
            value = Maps.copyOf(value);
            gains = List.copyOf(gains);
        }

        Money gain() {
            return Money.sum(gains);
        }
    }

    /** The cash in {@code payout}: with no parent, what's past the value of the shares distributed in kind. */
    Money cashOf(Money payout) {
        return parent() == null ? payout.minus(windUp.sharesDistributedValue()).atLeastZero() : payout;
    }

    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    @Statute(act = Act.INCOME_TAX_ACT, section = "69(5)", name = "Property appropriated on winding-up")
    InKind inKind(Money cash) {
        var distributed = windUp.getSharesDistributed();
        if (distributed.isEmpty()) {
            return InKind.NONE;
        }
        Money whole = cash.plus(windUp.sharesDistributedValue());
        // Each holder's weight: its shares, or with holders listed and something paid, its part of the whole's money
        // by its classes (listedParts), what they leave no listed holder's.
        boolean byShares = holders.isEmpty() || !whole.isPositive();
        Map<PartyId, BigDecimal> shareWeights = new LinkedHashMap<>(weights());
        BigDecimal sharesOutside = unlisted();
        if (sharesOutside.signum() == 0 && shareWeights.values().stream().allMatch(w -> w.signum() == 0)) {
            // No holder in the request and no shares entered: all of it is no listed holder's.
            sharesOutside = BigDecimal.ONE;
        }
        BigDecimal sharesTotal = shareWeights.values().stream().reduce(sharesOutside, BigDecimal::add);
        Map<PartyId, Money> paidParts = byShares ? Map.of() : listedParts(whole);
        Money paidOutside = byShares
                ? Money.ZERO
                : whole.minus(Money.sum(paidParts.values())).atLeastZero();
        var paidWeights = new LinkedHashMap<PartyId, WorkingMoney>();
        paidParts.forEach((h, part) -> paidWeights.put(h, part.toWorking()));
        Money paidTotal = Money.sum(paidParts.values()).plus(paidOutside);
        var sharesShared = SharedBy.builder()
                .shares(shareWeights)
                .sharesOutside(sharesOutside)
                .paid(paidWeights)
                .paidOutside(paidOutside.toWorking())
                .byShares(byShares)
                .build();
        var received = new LinkedHashMap<CorporationId, List<WindUpPaidOut.SharesReceived>>();
        var value = new LinkedHashMap<CorporationId, Money>();
        holders.forEach(h -> {
            received.put(h, new ArrayList<>());
            value.put(h, Money.ZERO);
        });
        var gains = new ArrayList<Money>();
        for (var d : distributed) {
            var fairMarketValue = sharesShared.of(d.value());
            var costAmount = sharesShared.of(d.getAdjustedCostBase());
            Money parentsGain = Money.ZERO;
            for (var h : holders) {
                Money fmv = getRequired(fairMarketValue, h);
                Money cost = getRequired(costAmount, h);
                boolean isParent = h.equals(parent());
                if (isParent) {
                    parentsGain = fmv.minus(cost);
                }
                value.merge(h, fmv, Money::plus);
                // Its shares of those distributed by its weight: shares times its weight's exact share of the total,
                // to 16 digits.
                BigDecimal shares = byShares
                        ? (sharesTotal.signum() == 0
                                ? BigDecimal.ZERO
                                : Ratio.of(getRequired(shareWeights, h), sharesTotal)
                                        .timesCount(d.getShares(), MathContext.DECIMAL64))
                        : (!paidTotal.isPositive()
                                ? BigDecimal.ZERO
                                : Ratio.of(getRequired(paidParts, h), paidTotal)
                                        .timesCount(d.getShares(), MathContext.DECIMAL64));
                if (shares.signum() > 0) {
                    getRequired(received, h)
                            .add(WindUpPaidOut.SharesReceived.builder()
                                    .corporationId(d.getCorporationId())
                                    .shares(shares.stripTrailingZeros())
                                    .cost(
                                            isParent
                                                    ? cost.plus(d.findBumpDesignated()
                                                            .orElse(Money.ZERO))
                                                    : fmv)
                                    .build());
                }
            }
            gains.add(d.value().minus(d.getAdjustedCostBase()).minus(parentsGain));
        }
        return InKind.builder().received(received).value(value).gains(gains).build();
    }

    /**
     * How inKind shares a distributed share's value and cost among the holders: by their shares, or by what each listed
     * holder is paid of the whole, the rest no listed holder's.
     */
    @Builder
    private record SharedBy(
            Map<PartyId, BigDecimal> shares,
            BigDecimal sharesOutside,
            Map<PartyId, WorkingMoney> paid,
            WorkingMoney paidOutside,
            boolean byShares) {

        SharedBy {
            shares = Maps.copyOf(shares);
            requireNonNull(sharesOutside);
            paid = Maps.copyOf(paid);
            requireNonNull(paidOutside);
        }

        Map<PartyId, Money> of(Money amount) {
            return byShares
                    ? amount.sharedAmong(shares, sharesOutside)
                    : amount.sharedAmongByFigures(paid, paidOutside);
        }
    }

    /**
     * Each holder the request lists' part of {@code whole}, its shareholders' then its other shareholders', in the
     * request's order: what each class is paid, among its issued shares, by every listed holder's shares of them; with
     * no shares issued, its shareholders' alike.
     */
    private Map<PartyId, Money> listedParts(Money whole) {
        var parts = new LinkedHashMap<PartyId, Money>();
        if (classes.isEmpty()) {
            parts.putAll(whole.sharedAmong(equally()));
            return parts;
        }
        holders.forEach(h -> parts.put(h, Money.ZERO));
        windUp.getOtherShareholders().forEach(o -> parts.putIfAbsent(o.getHolderId(), Money.ZERO));
        var payouts = classPayouts(whole);
        for (int k = 0; k < classes.size(); k++) {
            var held = classes.get(k);
            if (!held.listed().isEmpty()) {
                payouts.get(k)
                        .sharedAmong(held.listed(), held.unlistedByAnyone())
                        .forEach((h, part) -> parts.merge(h, part, Money::plus));
            }
        }
        return parts;
    }

    /**
     * What each class pays and returns, each among its issued shares, a holder's by its shares of them.
     *
     * @param byClassInKind each class's, the value of the shares in kind each holder receives spread over its classes
     *                      by its parts of them ({@link #oneSplit}); none where the payout is all of it
     */
    @Builder
    private record ClassParts(
            List<Map<CorporationId, Money>> byClassPaid,
            List<Map<CorporationId, Money>> byClassReturned,
            List<Map<CorporationId, Money>> byClassInKind,
            Map<CorporationId, Money> paid,
            Map<CorporationId, Money> returned) {

        ClassParts {
            byClassPaid = List.copyOf(byClassPaid);
            byClassReturned = List.copyOf(byClassReturned);
            byClassInKind = List.copyOf(byClassInKind);
            paid = Maps.copyOf(paid);
            returned = Maps.copyOf(returned);
        }
    }

    private ClassParts classParts(Money payout) {
        var payouts = classPayouts(payout);
        var byClassPaid = new ArrayList<Map<CorporationId, Money>>();
        var byClassReturned = new ArrayList<Map<CorporationId, Money>>();
        var paid = new LinkedHashMap<CorporationId, Money>();
        var returned = new LinkedHashMap<CorporationId, Money>();
        holders.forEach(h -> {
            paid.put(h, Money.ZERO);
            returned.put(h, Money.ZERO);
        });
        var splits = classSplits(payout);
        for (int k = 0; k < classes.size(); k++) {
            var held = classes.get(k);
            var classPaid = shareholdersOf(held, payouts.get(k));
            var classReturned = returnedTo(held, classPaid, splits.get(k));
            byClassPaid.add(classPaid);
            byClassReturned.add(classReturned);
            classPaid.forEach((h, part) -> paid.merge(h, part, Money::plus));
            classReturned.forEach((h, part) -> returned.merge(h, part, Money::plus));
        }
        return ClassParts.builder()
                .byClassPaid(byClassPaid)
                .byClassReturned(byClassReturned)
                .byClassInKind(List.of())
                .paid(paid)
                .returned(returned)
                .build();
    }

    /**
     * Paid out before the winding-up into its parent, the shares in kind beside the money ({@code money}): what each
     * class pays and returns from its money by the one split ({@link #oneSplit}), each holder's money its part less its
     * shares' value, its paid-up capital returned its money less its dividend on the class ({@link #classSplits}).
     */
    private ClassParts moneyParts(Money money) {
        var split = oneSplit(money);
        var splits = classSplits(money);
        var byClassPaid = new ArrayList<Map<CorporationId, Money>>();
        var byClassReturned = new ArrayList<Map<CorporationId, Money>>();
        var byClassInKind = new ArrayList<Map<CorporationId, Money>>();
        var paid = new LinkedHashMap<CorporationId, Money>();
        var returned = new LinkedHashMap<CorporationId, Money>();
        holders.forEach(h -> {
            paid.put(h, Money.ZERO);
            returned.put(h, Money.ZERO);
        });
        for (int k = 0; k < classes.size(); k++) {
            var held = classes.get(k);
            var classPaid = new LinkedHashMap<CorporationId, Money>();
            var classInKind = new LinkedHashMap<CorporationId, Money>();
            for (var h : held.shares().keySet()) {
                classPaid.put(h, split.listed().get(k).getOrDefault(h, Money.ZERO));
                classInKind.put(h, split.inKind().get(k).getOrDefault(h, Money.ZERO));
            }
            var classReturned = returnedTo(held, classPaid, splits.get(k));
            byClassPaid.add(classPaid);
            byClassReturned.add(classReturned);
            byClassInKind.add(classInKind);
            classPaid.forEach((h, part) -> paid.merge(h, part, Money::plus));
            classReturned.forEach((h, part) -> returned.merge(h, part, Money::plus));
        }
        return ClassParts.builder()
                .byClassPaid(byClassPaid)
                .byClassReturned(byClassReturned)
                .byClassInKind(byClassInKind)
                .paid(paid)
                .returned(returned)
                .build();
    }

    /**
     * Winding up into its parent (s. 88(1)) with shares in kind beside the money: the money and the shares are split as
     * one ({@link #oneSplit}), each class's and each holder's money its part less its shares, wherever the classes'
     * parts are read.
     */
    private boolean splitAsOne() {
        return !classes.isEmpty()
                && parent() != null
                && !windUp.getSharesDistributed().isEmpty();
    }

    /**
     * Paid out before the winding-up into its parent (s. 88(1), not distributing on it), with shares in kind beside
     * the money: the s. 84(2) payout is the money alone, each class's and each holder's by the one split.
     */
    private boolean paidOutBeside() {
        return splitAsOne() && !windUp.isDistributedOnWindingUp();
    }

    /**
     * Each class with shares issued, what it distributes ({@link #classPayouts}) and each listed holder's part of it, by
     * its shares of the class's issued, the shares no one listed holds losing every tie.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    List<WindUpPaidOut.ShareClass> shareClasses(Money payout) {
        if (splitAsOne()) {
            var split = oneSplit(payout);
            return shareClasses(split.classMoney(), split.listed());
        }
        var payouts = classPayouts(payout);
        var listed = new ArrayList<Map<PartyId, Money>>();
        for (int k = 0; k < classes.size(); k++) {
            var held = classes.get(k);
            listed.add(
                    held.listed().isEmpty()
                            ? Map.of()
                            : payouts.get(k).sharedAmong(held.listed(), held.unlistedByAnyone()));
        }
        return shareClasses(payouts, listed);
    }

    /**
     * With a parent (s. 88(1)), shares distributed in kind beside the money ({@code money}): each class's money and each
     * listed holder's in it, by the one split (docs/model/corporate-tax.md, Conventions). The whole, the money and the
     * shares' value, by the classes' rights; each listed holder's part of each class's ({@link #listedParts}), its
     * shares' value ({@link #inKind}'s weights) spread over its classes by those parts, its money in a class its part
     * less that; the shares no one listed holds alike; a class's money the sum of its holders'.
     */
    private OneSplit oneSplit(Money money) {
        Money whole = money.plus(windUp.sharesDistributedValue());
        var payouts = classPayouts(whole);
        var listedParts = listedParts(whole);
        var parts = new LinkedHashMap<PartyId, WorkingMoney>();
        listedParts.forEach((h, part) -> parts.put(h, part.toWorking()));
        WorkingMoney outside =
                whole.minus(Money.sum(listedParts.values())).atLeastZero().toWorking();
        var value = new LinkedHashMap<PartyId, Money>();
        parts.keySet().forEach(h -> value.put(h, Money.ZERO));
        Money outsideValue = Money.ZERO;
        for (var d : windUp.getSharesDistributed()) {
            var shared = d.value().sharedAmongByFigures(parts, outside);
            shared.forEach((h, part) -> value.merge(h, part, Money::plus));
            outsideValue = outsideValue.plus(d.value().minus(Money.sum(shared.values())));
        }
        var listed = new ArrayList<Map<PartyId, Money>>();
        var inKind = new ArrayList<Map<PartyId, Money>>();
        var unlisted = new LinkedHashMap<Integer, WorkingMoney>();
        var classMoney = new ArrayList<Money>();
        for (int k = 0; k < classes.size(); k++) {
            var held = classes.get(k);
            var byHolder = held.listed().isEmpty()
                    ? new LinkedHashMap<PartyId, Money>()
                    : new LinkedHashMap<>(payouts.get(k).sharedAmong(held.listed(), held.unlistedByAnyone()));
            listed.add(byHolder);
            inKind.add(new LinkedHashMap<>());
            unlisted.put(k, payouts.get(k).minus(Money.sum(byHolder.values())).toWorking());
            classMoney.add(payouts.get(k));
        }
        value.forEach((h, v) -> {
            if (v.isZero()) {
                return;
            }
            var weights = new LinkedHashMap<Integer, WorkingMoney>();
            for (int k = 0; k < classes.size(); k++) {
                var part = listed.get(k).get(h);
                if (part != null) {
                    weights.put(k, part.toWorking());
                }
            }
            v.sharedAmongByFigures(weights).forEach((k, part) -> {
                listed.get(k).merge(h, part.negate(), Money::plus);
                inKind.get(k).put(h, part);
                classMoney.set(k, classMoney.get(k).minus(part));
            });
        });
        if (!outsideValue.isZero()) {
            outsideValue
                    .sharedAmongByFigures(unlisted)
                    .forEach((k, part) -> classMoney.set(k, classMoney.get(k).minus(part)));
        }
        return OneSplit.builder()
                .classMoney(classMoney)
                .listed(listed)
                .inKind(inKind)
                .build();
    }

    /**
     * @param classMoney each class's money, the sum of its holders'
     * @param listed     each class's, each listed holder's money in it
     * @param inKind     each class's, each listed holder's value of the shares in kind there
     */
    @Builder
    private record OneSplit(
            List<Money> classMoney, List<Map<PartyId, Money>> listed, List<Map<PartyId, Money>> inKind) {

        OneSplit {
            classMoney = List.copyOf(classMoney);
            listed = List.copyOf(listed);
            inKind = List.copyOf(inKind);
        }
    }

    private List<WindUpPaidOut.ShareClass> shareClasses(List<Money> funds, List<Map<PartyId, Money>> listed) {
        var byClass = new ArrayList<WindUpPaidOut.ShareClass>();
        for (int k = 0; k < classes.size(); k++) {
            var held = classes.get(k);
            var parts = listed.get(k);
            byClass.add(WindUpPaidOut.ShareClass.builder()
                    .id(held.shareClass().getId())
                    .fundsDistributed(funds.get(k))
                    .shareholders(parts.entrySet().stream()
                            .map(e -> WindUpPaidOut.ShareClass.Holder.builder()
                                    .holderId(e.getKey())
                                    .fundsDistributed(e.getValue())
                                    .build())
                            .toList())
                    .build());
        }
        return byClass;
    }

    /**
     * What each holder the request lists (its shareholders and other shareholders) is paid on its shares of every class
     * ({@link #classSplits}), summed over its classes, as {@link #shareholders} works it.
     */
    Map<PartyId, Money> paidToListed(Money payout) {
        var paid = new LinkedHashMap<PartyId, Money>();
        classSplits(payout).forEach(split -> split.paid().forEach((h, part) -> paid.merge(h, part, Money::plus)));
        return paid;
    }

    /** Each listed holder's dividend on its shares of every class ({@link #classSplits}), summed over its classes. */
    Map<PartyId, Money> dividendsToListed(Money payout) {
        var dividends = new LinkedHashMap<PartyId, Money>();
        classSplits(payout)
                .forEach(split -> split.dividends().forEach((h, part) -> dividends.merge(h, part, Money::plus)));
        return dividends;
    }

    /**
     * {@code holder}'s part of {@code payout} on its shares of each class it holds ({@link #classSplits}): what the
     * class pays it less its dividend on it, the paid-up capital returned, and its {@code kinds} (its dividend's kinds as
     * the wind-up gives them) among its classes by its dividend on each, capital first, then eligible, the rest
     * non-eligible (each its own dividend received on the shares, s. 83(2), 88(2)(b)(i), 89(14)), at the cent.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    List<WindUpPaidOut.ClassPart> classPartsOf(Money payout, PartyId holder, Dividends kinds) {
        var splits = classSplits(payout);
        var paid = new LinkedHashMap<ShareClassId, Money>();
        var dividends = new LinkedHashMap<ShareClassId, Money>();
        for (int k = 0; k < classes.size(); k++) {
            var split = splits.get(k);
            if (classes.get(k).listed().containsKey(holder)) {
                var id = classes.get(k).shareClass().getId();
                paid.merge(id, split.paid().getOrDefault(holder, Money.ZERO), Money::plus);
                dividends.merge(id, split.dividends().getOrDefault(holder, Money.ZERO), Money::plus);
            }
        }
        var byKind = WindUpPaidOut.kindsWithin(kinds, dividends, null);
        return paid.entrySet().stream()
                .map(e -> WindUpPaidOut.ClassPart.builder()
                        .shareClassId(e.getKey())
                        .paidUpCapitalReturned(e.getValue().minus(getRequired(dividends, e.getKey())))
                        .dividends(byKind.getOrDefault(e.getKey(), Dividends.NONE))
                        .build())
                .toList();
    }

    /**
     * A class's split of what it pays among the holders the request lists: each one's money ({@code paid}) and its
     * dividend on the class ({@code dividends}).
     */
    @Builder
    private record ClassSplit(Map<PartyId, Money> paid, Map<PartyId, Money> dividends) {

        ClassSplit {
            paid = Maps.copyOf(paid);
            dividends = Maps.copyOf(dividends);
        }
    }

    /**
     * Each class's split of {@code payout} (with its parent's shares in kind beside it, the money's: {@link
     * #oneSplit}): what each listed holder is paid, by its shares of the class's issued ({@link #shareClasses}), and its
     * dividend. s. 84(2) deems the excess of what the class is paid over the paid-up capital that reduces a dividend on
     * the class, and each holder to receive "that proportion of the amount of the excess that the number of the shares
     * of that class held by the person ... is of the number of the issued shares of that class": the excess by the
     * holders' shares at the cent by the largest remainder, the shares no one listed holds losing every tie, none past
     * what it's paid ({@link #dividendsOn}). Its paid-up capital returned is what it's paid less that.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84(2)", name = "Distribution on winding-up")
    private List<ClassSplit> classSplits(Money payout) {
        boolean beside = splitAsOne();
        var split = beside ? oneSplit(payout) : null;
        var payouts = beside ? requireNonNull(split).classMoney() : classPayouts(payout);
        var splits = new ArrayList<ClassSplit>();
        for (int k = 0; k < classes.size(); k++) {
            var held = classes.get(k);
            Money money = payouts.get(k).atLeastZero();
            Map<PartyId, Money> paid = held.listed().isEmpty()
                    ? Map.of()
                    : beside
                            ? new LinkedHashMap<>(requireNonNull(split).listed().get(k))
                            : money.sharedAmong(held.listed(), held.unlistedByAnyone());
            var dividends = dividendsOn(money.minus(money.min(held.paidUpCapital())), held, paid, money);
            splits.add(ClassSplit.builder().paid(paid).dividends(dividends).build());
        }
        return splits;
    }

    /**
     * The class's {@code excess} (s. 84(2)) among its issued shares, each listed holder's by its shares at the cent
     * within what it's {@code paid} of the class's {@code money}, the unlisted shares' the rest.
     */
    private static Map<PartyId, Money> dividendsOn(Money excess, Held held, Map<PartyId, Money> paid, Money money) {
        var keys = List.copyOf(held.listed().keySet());
        int rest = keys.size();
        var exact = new LinkedHashMap<Integer, WorkingMoney>();
        var caps = new LinkedHashMap<Integer, Money>();
        Money listedPaid = Money.ZERO;
        for (int i = 0; i < rest; i++) {
            var h = keys.get(i);
            exact.put(
                    i,
                    excess.toWorking()
                            .times(Units.of(getRequired(held.listed(), h)).ratioTo(held.issued())));
            Money part = paid.getOrDefault(h, Money.ZERO).atLeastZero();
            caps.put(i, part);
            listedPaid = listedPaid.plus(part);
        }
        exact.put(
                rest,
                excess.toWorking()
                        .times(Units.of(held.unlistedByAnyone().max(BigDecimal.ZERO))
                                .ratioTo(held.issued())));
        caps.put(rest, money.minus(listedPaid).atLeastZero());
        var shared = Money.atTheCentWithin(exact, caps, rest);
        var dividends = new LinkedHashMap<PartyId, Money>();
        for (int i = 0; i < rest; i++) {
            dividends.put(keys.get(i), getRequired(shared, i));
        }
        return dividends;
    }

    /** The request's shareholders' paid-up capital returned on a class: what each is paid less its dividend on it. */
    private static Map<CorporationId, Money> returnedTo(
            Held held, Map<CorporationId, Money> classPaid, ClassSplit split) {
        var returned = new LinkedHashMap<CorporationId, Money>();
        held.shares()
                .keySet()
                .forEach(h -> returned.put(
                        h, getRequired(classPaid, h).minus(split.dividends().getOrDefault(h, Money.ZERO))));
        return returned;
    }

    /**
     * With no shares issued, each holder alike: its dividend its equal part of the {@code excess} (s. 84(2)) at the
     * cent within what it's {@code paid}, its paid-up capital returned the rest of that.
     */
    private Map<CorporationId, Money> alikeReturned(Map<CorporationId, Money> paid, Money excess) {
        var exact = new LinkedHashMap<CorporationId, WorkingMoney>();
        var caps = new LinkedHashMap<CorporationId, Money>();
        holders.forEach(h -> {
            exact.put(h, excess.proRata(BigDecimal.ONE, BigDecimal.valueOf(holders.size())));
            caps.put(h, getRequired(paid, h).atLeastZero());
        });
        var dividends = Money.atTheCentWithin(exact, caps, null);
        var back = new LinkedHashMap<CorporationId, Money>();
        holders.forEach(h -> back.put(h, getRequired(paid, h).minus(getRequired(dividends, h))));
        return back;
    }

    /** The request's shareholders' parts of {@code amount}, the class's, among every listed holder of it. */
    private static Map<CorporationId, Money> shareholdersOf(Held held, Money amount) {
        var all = amount.sharedAmong(held.listed(), held.unlistedByAnyone());
        var parts = new LinkedHashMap<CorporationId, Money>();
        held.shares().keySet().forEach(h -> parts.put(h, getRequired(all, h)));
        return parts;
    }

    /** Each holder's shares of all classes; no shares issued, each alike. */
    private Map<CorporationId, BigDecimal> weights() {
        var weights = new LinkedHashMap<CorporationId, BigDecimal>();
        holders.forEach(h -> weights.put(h, classes.isEmpty() ? BigDecimal.ONE : BigDecimal.ZERO));
        classes.forEach(held -> held.shares().forEach((h, n) -> weights.merge(h, n, BigDecimal::add)));
        return weights;
    }

    /** The shares of all classes no holder in the request holds. */
    private BigDecimal unlisted() {
        return classes.stream()
                .map(held -> held.issued()
                        .value()
                        .subtract(held.shares().values().stream().reduce(BigDecimal.ZERO, BigDecimal::add)))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Each holder alike: with no shares issued, nothing tells them apart. */
    private Map<CorporationId, BigDecimal> equally() {
        var weights = new LinkedHashMap<CorporationId, BigDecimal>();
        holders.forEach(h -> weights.put(h, BigDecimal.ONE));
        return weights;
    }

    /** The holder's shares of each class it holds, by the class's place in the request. */
    private Map<Integer, BigDecimal> sharesOf(CorporationId holder) {
        var shares = new LinkedHashMap<Integer, BigDecimal>();
        for (int k = 0; k < classes.size(); k++) {
            var n = classes.get(k).shares().get(holder);
            if (n != null) {
                shares.put(k, n);
            }
        }
        return shares;
    }

    /**
     * s. 88(1)(b): the greater of (i) the lesser of the paid-up capital of the parent's shares and the net cost amount,
     * and (ii) their adjusted cost base, less that cost base, at the cent. The paid-up capital is the law's figure for
     * those shares (s. 89(1) "paid-up capital" (a): each class's over its issued shares), a working figure no line
     * writes ({@link #paidUpCapitalOf}).
     */
    private Money parentsGain(CorporationId parent, Money payout) {
        return paidUpCapitalOf(parent)
                .min(payout.toWorking())
                .minus(costBaseOf(parent).toWorking())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .atLeastZero();
    }

    /** The paid-up capital of {@code holder}'s shares, every class's, unrounded (s. 89(1) "paid-up capital" (a)). */
    private WorkingMoney paidUpCapitalOf(CorporationId holder) {
        WorkingMoney paidUpCapital = WorkingMoney.ZERO;
        for (var k : classes) {
            var shares = k.shares().get(holder);
            if (shares != null) {
                paidUpCapital = paidUpCapital.plus(
                        k.paidUpCapital().toWorking().times(Units.of(shares).ratioTo(k.issued())));
            }
        }
        return paidUpCapital;
    }

    private Money costBaseOf(CorporationId holder) {
        Money costBase = Money.ZERO;
        for (var k : classes) {
            if (k.shares().containsKey(holder)) {
                costBase = costBase.plus(getRequired(k.costBases(), holder));
            }
        }
        return costBase;
    }

    /**
     * Paid out before the winding-up, the parent's shares are disposed of on it for the greater of the lesser of the
     * paid-up capital left on them and the net cost amount ((d)(i): the cost amount of the shares it still holds, to be
     * distributed in kind) and the cost base left (s. 88(1)(b)): what that adds to its gain past the cost base left,
     * each class's {@code returnedByClass} having come off that class's cost base first, nil at least (s.
     * 53(2)(a)(ii), what's past it a gain already, s. 40(3)).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    private Money heldAtTheWindingUp(CorporationId parent, Money returned, ClassParts parts, Money policiesCost) {
        return paidUpCapitalOf(parent)
                .minus(returned.toWorking())
                .min(windUp.sharesDistributedCostAmount().plus(policiesCost).toWorking())
                .minus(costBaseLeft(parent, parts).toWorking())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .atLeastZero();
    }

    /**
     * The parent's adjusted cost base of its shares immediately before the winding-up (s. 88(1)(b)(ii)), {@code payout}
     * paid out before it: each class's cost base less what that class returned to it, nil at least (s. 53(2)(a)(ii),
     * what's past it a gain already, s. 40(3)); distributing on the winding-up, nothing returned, its cost base.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    Money parentsCostBaseLeft(CorporationId parent, Money payout) {
        return paidOutBeside() ? costBaseLeft(parent, moneyParts(payout)) : costBaseOf(parent);
    }

    private Money costBaseLeft(CorporationId parent, ClassParts parts) {
        Money costBaseLeft = Money.ZERO;
        for (int k = 0; k < classes.size(); k++) {
            var held = classes.get(k);
            if (held.shares().containsKey(parent)) {
                costBaseLeft = costBaseLeft.plus(getRequired(held.costBases(), parent)
                        .minus(getRequired(parts.byClassReturned().get(k), parent))
                        .atLeastZero());
            }
        }
        return costBaseLeft;
    }

    /** Another holder's gain or loss on the shares it gives up for {@code received}, class by class. */
    private Money distributedGainOrLoss(
            CorporationId holder, Money received, ClassParts parts, LocalDate windingUp, Rate smallHoldingThreshold) {
        var losses = new ShareLosses(windingUp, smallHoldingThreshold);
        var weights = sharesOf(holder);
        if (weights.size() <= 1) {
            Money cost = Money.ZERO;
            Money before = Money.ZERO;
            for (var k : weights.keySet()) {
                cost = cost.plus(getRequired(classes.get(k).costBases(), holder));
                before = before.plus(losses.countedBefore(classes.get(k), holder));
            }
            Money dividends = before;
            if (weights.size() == 1) {
                var k = weights.keySet().iterator().next();
                if (byShare(classes.get(k), holder, received.minus(cost))) {
                    return losses.lossByShare(classes.get(k), holder, received.minus(cost), Money.ZERO, false);
                }
            }
            return WoundUpShares.gainOrLoss(received, cost, false, () -> dividends);
        }
        Money gain = Money.ZERO;
        for (var k : weights.keySet()) {
            var held = classes.get(k);
            Money proceeds = getRequired(parts.byClassPaid().get(k), holder);
            Money before = losses.countedBefore(held, holder);
            Money classGain = proceeds.minus(getRequired(held.costBases(), holder));
            gain = gain.plus(
                    byShare(held, holder, classGain)
                            ? losses.lossByShare(held, holder, classGain, Money.ZERO, false)
                            : WoundUpShares.gainOrLoss(
                                    proceeds, getRequired(held.costBases(), holder), false, () -> before));
        }
        return gain;
    }

    @RequiredArgsConstructor
    private final class PayoutShare {
        private final ClassParts parts;
        private final ShareLosses losses;

        /**
         * Each holder's part written at the cent, as its slips have it (the T5's boxes): its paid-up capital returned
         * and each kind of dividend shared among the holders by what each is paid beyond its capital returned, by the
         * largest remainder, so the parts add up to the payout as its slips write it, what the holders outside the
         * request are paid beyond theirs losing every tie.
         */
        List<WindUpPaidOut.Shareholder> shared(
                Dividends dividends,
                Map<CorporationId, Money> paid,
                Map<CorporationId, Money> back,
                InKind inKind,
                Money policiesCost) {
            // Each holder's dividend (what it's paid less its capital returned), the holders outside the request the
            // rest's; each kind among them within each one's dividend (WindUpPaidOut.kindsWithin).
            var own = new LinkedHashMap<Integer, Money>();
            for (int i = 0; i < holders.size(); i++) {
                var h = holders.get(i);
                own.put(i, getRequired(paid, h).minus(getRequired(back, h)).atLeastZero());
            }
            int rest = holders.size();
            own.put(rest, dividends.total().minus(Money.sum(own.values())).atLeastZero());
            var kinds = WindUpPaidOut.kindsWithin(dividends, own, rest);
            var capital = new LinkedHashMap<CorporationId, Money>();
            var eligible = new LinkedHashMap<CorporationId, Money>();
            var nonEligible = new LinkedHashMap<CorporationId, Money>();
            for (int i = 0; i < holders.size(); i++) {
                var kind = getRequired(kinds, i);
                capital.put(holders.get(i), kind.capital());
                eligible.put(holders.get(i), kind.eligible());
                nonEligible.put(holders.get(i), kind.nonEligible());
            }
            var shareholders = new ArrayList<WindUpPaidOut.Shareholder>();
            for (var h : holders) {
                Money capitalDividend = getRequired(capital, h);
                Money eligibleDividend = getRequired(eligible, h);
                Money nonEligibleDividend = getRequired(nonEligible, h);
                var excluded = excludedPart(h, losses.windingUp, losses.smallHoldingThreshold);
                boolean isParent = h.equals(parent());
                // Where it has a parent, no s. 84(2) (s. 88(1)(d.1)): the others' shares received in kind are proceeds.
                Money inKindProceeds = parent() == null || isParent
                        ? Money.ZERO
                        : inKind.value().getOrDefault(h, Money.ZERO);
                Money gain = gainOrLoss(
                        h,
                        getRequired(back, h),
                        capitalDividend.plus(eligibleDividend).plus(nonEligibleDividend),
                        excluded,
                        inKindProceeds);
                if (isParent && (!windUp.getSharesDistributed().isEmpty() || policiesCost.isPositive())) {
                    gain = gain.plus(heldAtTheWindingUp(h, getRequired(back, h), parts, policiesCost));
                }
                shareholders.add(WindUpPaidOut.Shareholder.builder()
                        .parent(isParent)
                        .corporationId(h)
                        .paidUpCapitalReturned(getRequired(back, h))
                        .capitalDividend(capitalDividend)
                        .eligibleDividend(eligibleDividend)
                        .nonEligibleDividend(nonEligibleDividend)
                        .sharesGainOrLoss(gain)
                        .lessDividendsReceived(
                                isParent
                                        ? null
                                        : lessDividendsReceived(
                                                gain,
                                                gainInFull(h, getRequired(back, h), inKindProceeds, parts, false)))
                        .windUpDividendsExcluded(allExcluded(h, excluded))
                        .sharesReceived(inKind.received().getOrDefault(h, List.of()))
                        .build());
            }
            return shareholders;
        }

        /**
         * The holder's capital gain on the shares it gives up (negative: its loss), by {@link
         * WoundUpShares#gainOrLoss}, share by share (s. 54 "proceeds of disposition" (j), s. 112(3)(b): the dividends
         * "on the share"): a holder of shares of more than one class has each class's gain or loss, the shares of a
         * class alike (identical properties, s. 47(1)), its capital returned, cost base and dividends its own; of the
         * winding-up's dividends on a class, the part on its shares s. 112(3.01) leaves out ({@code excluded}, by
         * class) doesn't count.
         */
        private Money gainOrLoss(
                CorporationId holder,
                Money returned,
                Money dividends,
                Map<Integer, BigDecimal> excluded,
                Money inKindProceeds) {
            var weights = sharesOf(holder);
            if (weights.size() <= 1) {
                Money cost = Money.ZERO;
                // No shares entered: none it establishes s. 112(3.01)(b) for.
                Money received = weights.isEmpty() ? dividends : Money.ZERO;
                for (var k : weights.keySet()) {
                    cost = cost.plus(getRequired(classes.get(k).costBases(), holder));
                    received = received.plus(losses.countedBefore(classes.get(k), holder))
                            .plus(counted(dividends, getRequired(excluded, k), getRequired(weights, k)));
                }
                Money counted = received;
                if (weights.size() == 1 && !holder.equals(parent())) {
                    var k = weights.keySet().iterator().next();
                    Money classGain = returned.plus(inKindProceeds).minus(cost);
                    if (byShare(classes.get(k), holder, classGain)) {
                        return losses.lossByShare(
                                classes.get(k),
                                holder,
                                classGain,
                                dividends,
                                smallHolding(holder, losses.smallHoldingThreshold));
                    }
                }
                return WoundUpShares.gainOrLoss(
                        returned.plus(inKindProceeds), cost, holder.equals(parent()), () -> counted);
            }
            Money gain = Money.ZERO;
            for (var k : weights.keySet()) {
                var held = classes.get(k);
                Money inKindHere = inKindProceeds.isZero()
                        ? Money.ZERO
                        : parts.byClassInKind().get(k).getOrDefault(holder, Money.ZERO);
                Money paid = getRequired(parts.byClassPaid().get(k), holder);
                Money classReturned = getRequired(parts.byClassReturned().get(k), holder);
                Money received = losses.countedBefore(held, holder)
                        .plus(counted(paid.minus(classReturned), getRequired(excluded, k), getRequired(weights, k)));
                Money classGain = classReturned.plus(inKindHere).minus(getRequired(held.costBases(), holder));
                if (!holder.equals(parent()) && byShare(held, holder, classGain)) {
                    gain = gain.plus(losses.lossByShare(
                            held,
                            holder,
                            classGain,
                            paid.minus(classReturned),
                            smallHolding(holder, losses.smallHoldingThreshold)));
                    continue;
                }
                gain = gain.plus(WoundUpShares.gainOrLoss(
                        classReturned.plus(inKindHere),
                        getRequired(held.costBases(), holder),
                        holder.equals(parent()),
                        () -> received));
            }
            return gain;
        }
    }

    /**
     * Another holder's gain or loss on the shares it gives up before s. 112(3)(b) takes the dividends received on them
     * off a loss, class by class as {@link PayoutShare#gainOrLoss} and {@link #distributedGainOrLoss} work it: what it
     * receives for them, its capital returned ({@code returned}, with {@code inKindProceeds}) or, distributing into a
     * parent ({@code distributed}), its part of the distribution, less their adjusted cost base.
     */
    private Money gainInFull(
            CorporationId holder, Money returned, Money inKindProceeds, ClassParts parts, boolean distributed) {
        var weights = sharesOf(holder);
        if (weights.size() <= 1) {
            Money cost = Money.ZERO;
            for (var k : weights.keySet()) {
                cost = cost.plus(getRequired(classes.get(k).costBases(), holder));
            }
            return returned.plus(inKindProceeds).minus(cost);
        }
        Money gain = Money.ZERO;
        for (var k : weights.keySet()) {
            Money proceeds = distributed
                    ? getRequired(parts.byClassPaid().get(k), holder)
                    : getRequired(parts.byClassReturned().get(k), holder)
                            .plus(
                                    inKindProceeds.isZero()
                                            ? Money.ZERO
                                            : parts.byClassInKind().get(k).getOrDefault(holder, Money.ZERO));
            gain = gain.plus(proceeds.minus(getRequired(classes.get(k).costBases(), holder)));
        }
        return gain;
    }

    /**
     * What s. 112(3)(b) took off a holder's loss on its shares: its {@code gain} less its gain {@code inFull}, none when
     * nil.
     */
    private static @Nullable Money lessDividendsReceived(Money gain, Money inFull) {
        Money less = gain.minus(inFull);
        return less.isZero() ? null : less;
    }

    /**
     * What counts of the winding-up's {@code dividends} on the holder's {@code shares} of a class: the part on those of
     * them s. 112(3.01) leaves out ({@code excluded}) doesn't, at the cent.
     */
    private static Money counted(Money dividends, BigDecimal excluded, BigDecimal shares) {
        if (excluded.signum() == 0) {
            return dividends;
        }
        return dividends.minus(dividends.times(Ratio.of(excluded, shares)));
    }

    /** Whether s. 112(3.01) leaves out all the winding-up's dividends on the holder's shares. */
    private boolean allExcluded(CorporationId holder, Map<Integer, BigDecimal> excluded) {
        var shares = sharesOf(holder);
        return !shares.isEmpty()
                && shares.entrySet().stream()
                        .allMatch(e -> getRequired(excluded, e.getKey()).compareTo(e.getValue()) == 0);
    }

    /** Whether the holder's loss on its shares of the class is worked share by share: a loss on more than one holding. */
    private static boolean byShare(Held held, CorporationId holder, Money gain) {
        return gain.isLessThan(Money.ZERO)
                && held.holdings().getOrDefault(holder, List.of()).size() > 1;
    }

    @RequiredArgsConstructor
    private static final class ShareLosses {
        private final LocalDate windingUp;
        private final Rate smallHoldingThreshold;

        /**
         * The holder's loss on its shares of the class held in more than one holding: the shares identical, their cost
         * averaged (s. 47(1)), so each holding's part of the class's {@code gain} by its shares; a loss on a share less
         * the dividends received on it (s. 112(3)(b): "on the share"), those before the winding-up the holding's and
         * the winding-up's {@code dividends} by its shares, but those s. 112(3.01) leaves out (the holder owning 5% or
         * less, {@code small}, and the holding owned throughout the 365 days); nil at least share by share, so no
         * holding's dividends shelter another's loss; the total at the cent, half up.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
        Money lossByShare(Held held, CorporationId holder, Money gain, Money dividends, boolean small) {
            var holdings = held.holdings().getOrDefault(holder, List.of());
            BigDecimal shares =
                    holdings.stream().map(WindUpYear.Holding::getShares).reduce(BigDecimal.ZERO, BigDecimal::add);
            // Each holding's part exact (its shares over all, the amounts in dollars), so a loss exactly half a cent
            // from the cent is written up, as the law's unrounded figure would be.
            Ratio loss = Ratio.ZERO;
            for (var holding : holdings) {
                var since = holding.findOwnedSince().orElse(null);
                Ratio part = Ratio.of(holding.getShares(), shares);
                Ratio own = Ratio.inDollars(gain)
                        .times(part)
                        .plus(Ratio.inDollars(ExcludedDividends.counted(
                                holding.getDividendsReceived(),
                                holding.getDividends(),
                                holder,
                                since,
                                windingUp,
                                smallHoldingThreshold)));
                if (!(small && ShareLoss.ownedThroughout(since, windingUp))) {
                    own = own.plus(Ratio.inDollars(dividends).times(part));
                }
                loss = loss.plus(own.min(Ratio.ZERO));
            }
            return Money.ofDollars(loss);
        }

        /** The dividends received on the holder's shares of the class before the winding-up that s. 112(3)(b) counts. */
        Money countedBefore(Held held, CorporationId holder) {
            Money counted = Money.ZERO;
            for (var holding : held.holdings().getOrDefault(holder, List.of())) {
                counted = counted.plus(ExcludedDividends.counted(
                        holding.getDividendsReceived(),
                        holding.getDividends(),
                        holder,
                        holding.findOwnedSince().orElse(null),
                        windingUp,
                        smallHoldingThreshold));
            }
            return counted;
        }
    }

    /**
     * Of the holder's shares of each class it holds, by the class's place, those s. 112(3.01) leaves the winding-up's
     * dividends on out of its loss: none unless it and its persons not at arm's length when it receives them, at the
     * distribution, own 5% or less of each class as held immediately before ((a)); then its holdings' shares acquired
     * 365 days or more before ((b)).
     */
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "112(3.01)",
            name = "Loss on share that is capital property — excluded dividends")
    private Map<Integer, BigDecimal> excludedPart(
            CorporationId holder, LocalDate windingUp, Rate smallHoldingThreshold) {
        var part = new LinkedHashMap<Integer, BigDecimal>();
        boolean small = smallHolding(holder, smallHoldingThreshold);
        sharesOf(holder).forEach((k, n) -> {
            BigDecimal owned = BigDecimal.ZERO;
            if (small) {
                for (var holding : classes.get(k).holdings().getOrDefault(holder, List.of())) {
                    if (ShareLoss.ownedThroughout(holding.findOwnedSince().orElse(null), windingUp)) {
                        owned = owned.add(holding.getShares());
                    }
                }
            }
            part.put(k, owned);
        });
        return part;
    }

    /** s. 112(3.01)(a): the holder and its persons not at arm's length then own 5% or less of each class. */
    private boolean smallHolding(CorporationId holder, Rate smallHoldingThreshold) {
        return ShareLoss.smallHolding(
                shares(),
                holder,
                getRequired(shareholders, holder).notAtArmsLengthPersonsWhenReceived(),
                smallHoldingThreshold);
    }

    /**
     * Every share paid alike and returning alike: no redemption value, each class with the right to the remaining
     * property, and one class or no paid-up capital.
     */
    private boolean alike() {
        return classes.stream().allMatch(held -> held.redemptionValue() == null && held.remainingProperty())
                && (classes.size() <= 1
                        || classes.stream()
                                .allMatch(held -> held.paidUpCapital().isZero()));
    }

    /**
     * What each class is paid: each class with a redemption value that value first, as far as {@code payout} goes
     * (short of their total, shared pro rata to the values: the classes with fixed claims rank equally, nothing in the
     * request ranking them), the rest shared by the classes with the right to the remaining property on dissolution by
     * their issued shares; each class's part exact ({@link Ratio}), then at the cent among the classes by the largest
     * remainder, a tie to the class with the larger part (docs/model/conventions.md: what each class is paid, at the
     * cent among the classes).
     */
    private List<Money> classPayouts(Money payout) {
        var byClass = new ArrayList<Money>();
        if (classes.isEmpty()) {
            return byClass;
        }
        Money claims = Money.ZERO;
        for (var held : classes) {
            Money redemptionValue = held.redemptionValue();
            if (redemptionValue != null) {
                claims = claims.plus(redemptionValue);
            }
        }
        Money all = payout.atLeastZero();
        Money redeemed = all.min(claims);
        Money rest = all.minus(redeemed);
        Units pooled = Units.ZERO;
        for (var held : classes) {
            if (held.remainingProperty()) {
                pooled = pooled.plus(held.issued());
            }
        }
        if (pooled.signum() == 0) {
            throw new IllegalArgumentException(WindUpYear.NO_REMAINING_PROPERTY);
        }
        var exact = new LinkedHashMap<Integer, Ratio>();
        for (int k = 0; k < classes.size(); k++) {
            var held = classes.get(k);
            Ratio part = Ratio.ZERO;
            Money redemptionValue = held.redemptionValue();
            if (redemptionValue != null && claims.isPositive()) {
                part = part.plus(Ratio.inDollars(redeemed).times(Ratio.of(redemptionValue, claims)));
            }
            if (held.remainingProperty()) {
                part = part.plus(Ratio.inDollars(rest).times(held.issued().ratioTo(pooled)));
            }
            exact.put(k, part);
            byClass.add(Money.ZERO);
        }
        all.sharedAmongByRatios(exact).forEach(byClass::set);
        return byClass;
    }
}
