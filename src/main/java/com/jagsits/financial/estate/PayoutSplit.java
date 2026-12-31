package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FixedClaimShare;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.OtherHolding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A corporation's wind-up shared among its holders: the deceased's holdings, the request's other holdings and the outside
 * holders, each one's value, residual and part of the wind-up's lines (docs/model/conventions.md, Splitting an amount at
 * the cent).
 */
final class PayoutSplit {

    private PayoutSplit() {}

    /**
     * A holder of a corporation's payout, as {@link #payout} shares it: a deceased's holding (its place among the
     * corporation's holdings in the request), another holding (after them), or the outside holders, what neither takes
     * (last); a tie goes to the larger part, then the first in the request's order, the outside holders last.
     */
    @Builder
    record PayoutHolder(int index) {

        static final PayoutHolder OUTSIDE =
                PayoutHolder.builder().index(Integer.MAX_VALUE).build();

        static PayoutHolder of(SharesAtDeathRequest request, Holding holding) {
            var holdings = holdings(request, holding.getCorporationId());
            for (int i = 0; i < holdings.size(); i++) {
                var h = holdings.get(i);
                if (h.getHolderId().equals(holding.getHolderId())) {
                    return PayoutHolder.builder().index(i).build();
                }
            }
            throw new IllegalArgumentException("Not a holding of the request: " + holding);
        }

        // Identity on purpose: two other holdings alike are two entries of the request, each its own place.
        @SuppressWarnings("ReferenceEquality")
        static PayoutHolder of(SharesAtDeathRequest request, OtherHolding other) {
            int at = holdings(request, other.getCorporationId()).size();
            var others = others(request, other.getCorporationId());
            for (int i = 0; i < others.size(); i++) {
                if (others.get(i) == other) {
                    return PayoutHolder.builder().index(at + i).build();
                }
            }
            throw new IllegalArgumentException("Not another holding of the request: " + other);
        }
    }

    /**
     * A holder's part of a corporation's payout: its value (the fixed claims' parts and the residual's), the residual
     * shares' part of it, what a lower payout lowers, and its part of the wind-up.
     */
    @Builder
    record PayoutPart(Money value, Money residual, WindUpPaidOut windUp) {}

    /**
     * Every holder's part of a corporation's wind-up {@code whole} at once, the deceased's holdings, the other holdings
     * and the outside holders alike (docs/model/conventions.md, Splitting an amount at the cent): where the request's
     * wind-up lists every holding's holders, their parts of the corporate tax calculator's classes ({@link #byClass}),
     * else shared at once ({@link #atOnce}); then the wind-up's lines among them by their values and paid-up capital
     * ({@link WindUpPaidOut#parts}), a tie to the larger part, then the first in the request, the outside holders
     * last.
     */
    static Map<PayoutHolder, PayoutPart> payout(
            SharesAtDeathRequest request, CorporationId corporation, WindUpPaidOut whole) {
        var holdings = holdings(request, corporation);
        var others = others(request, corporation);
        int totalHolders = holdings.size() + others.size();
        var holders = new ArrayList<PayoutHolder>(totalHolders);
        var payoutShares = new ArrayList<Ratio>(totalHolders);
        var claimShares = new ArrayList<List<FixedClaimShare>>(totalHolders);
        var paidUpCapitals = new ArrayList<@Nullable Money>(totalHolders);
        var windUpHolders = new ArrayList<List<PartyId>>(totalHolders);
        for (int i = 0; i < holdings.size(); i++) {
            var holding = holdings.get(i);
            holders.add(PayoutHolder.builder().index(i).build());
            payoutShares.add(holding.getPayoutRatio());
            claimShares.add(holding.getFixedClaimShares());
            paidUpCapitals.add(holding.findSharesPaidUpCapital().orElse(null));
            windUpHolders.add(holding.heldInTheWindUpBy());
        }
        for (int i = 0; i < others.size(); i++) {
            var other = others.get(i);
            holders.add(PayoutHolder.builder().index(holdings.size() + i).build());
            payoutShares.add(other.getPayoutRatio());
            claimShares.add(other.getFixedClaimShares());
            paidUpCapitals.add(other.findSharesPaidUpCapital().orElse(null));
            windUpHolders.add(other.heldInTheWindUpBy().map(List::of).orElse(List.of()));
        }
        var values = LinkedHashMap.<PayoutHolder, Money>newLinkedHashMap(totalHolders + 1);
        for (int i = 0; i < holders.size(); i++) {
            values.put(holders.get(i), Money.ZERO);
        }
        values.put(PayoutHolder.OUTSIDE, Money.ZERO);
        var residuals = new LinkedHashMap<PayoutHolder, Money>(values);
        WindUpYear windUp = null;
        for (var c : request.getCorporations()) {
            if (c.getId().equals(corporation)) {
                windUp = c.findWindUp().orElse(null);
                break;
            }
        }
        var splits = new ArrayList<WindUpPaidOut.Split>();
        if (windUp != null && listsEvery(windUp, whole, windUpHolders)) {
            byClass(windUp, whole, holders, windUpHolders, values, residuals);
            // Each holder's dividend on its shares of each class (s. 84(2)), as the corporate tax calculator splits
            // them; by the ids' values, as listsEvery matches them: a person's id and the wind-up's party id are two
            // types.
            var toListed = new HashMap<String, Money>();
            windUp.dividendsTo(whole.fundsDistributed())
                    .forEach((id, part) -> toListed.merge(id.value(), part, Money::plus));
            for (var ids : windUpHolders) {
                splits.add(WindUpPaidOut.Split.OfItsClasses.builder()
                        .dividend(ids.stream()
                                .map(id -> toListed.getOrDefault(id.value(), Money.ZERO))
                                .collect(Money.summing()))
                        .build());
            }
        } else {
            atOnce(
                    request,
                    corporation,
                    whole,
                    HolderShares.builder()
                            .holders(holders)
                            .payoutShares(payoutShares)
                            .claimShares(claimShares)
                            .build(),
                    values,
                    residuals);
            boolean oneClass = request.getFixedClaims().stream()
                    .noneMatch(claim -> claim.getCorporationId().equals(corporation));
            for (int i = 0; i < holders.size(); i++) {
                var paidUpCapital = paidUpCapitals.get(i);
                splits.add(
                        oneClass && paidUpCapital == null
                                ? WindUpPaidOut.Split.OneClass.builder()
                                        .share(payoutShares.get(i))
                                        .build()
                                : paidUpCapital != null
                                        ? WindUpPaidOut.Split.OwnPaidUpCapital.builder()
                                                .paidUpCapital(paidUpCapital)
                                                .build()
                                        : WindUpPaidOut.Split.ByValue.builder().build());
            }
        }
        return parts(whole, holders, splits, values, residuals);
    }

    /**
     * Whether the corporation's wind-up lists each holding's and other holding's holders among its shareholders, no
     * two holdings the same holder's, and its response shares its payout by class (shareClasses).
     */
    private static boolean listsEvery(WindUpYear windUp, WindUpPaidOut whole, List<List<PartyId>> windUpHolders) {
        if (whole.shareClasses().isEmpty()) {
            return false;
        }
        var listed = new HashSet<String>();
        windUp.getShareholders().forEach(h -> listed.add(h.getCorporationId().value()));
        windUp.getOtherShareholders().forEach(h -> listed.add(h.getHolderId().value()));
        var taken = new HashSet<String>();
        for (var ids : windUpHolders) {
            if (ids.isEmpty()) {
                return false;
            }
            for (var id : ids) {
                if (!listed.contains(id.value()) || !taken.add(id.value())) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Each holder's value its holders' parts of the wind-up's classes, as the corporate tax calculator shares them
     * (s. 84(2): each class's part of the payout, then the class's among its holders by their shares), its residual
     * their parts of the classes without a redemption value; what they leave the outside holders'.
     */
    private static void byClass(
            WindUpYear windUp,
            WindUpPaidOut whole,
            List<PayoutHolder> holders,
            List<List<PartyId>> windUpHolders,
            Map<PayoutHolder, Money> values,
            Map<PayoutHolder, Money> residuals) {
        var fixed = new HashSet<String>();
        windUp.getShareClasses().stream()
                .filter(k -> k.findRedemptionValue().isPresent())
                .forEach(k -> fixed.add(k.getId().value()));
        var holderOf = new HashMap<String, PayoutHolder>();
        for (int i = 0; i < holders.size(); i++) {
            for (var id : windUpHolders.get(i)) {
                holderOf.put(id.value(), holders.get(i));
            }
        }
        Money held = Money.ZERO;
        Money heldResidual = Money.ZERO;
        for (var k : whole.shareClasses()) {
            boolean residual = !fixed.contains(k.id().value());
            for (var part : k.shareholders()) {
                var holder = holderOf.get(part.holderId().value());
                if (holder != null) {
                    values.merge(holder, part.fundsDistributed(), Money::plus);
                    held = held.plus(part.fundsDistributed());
                    if (residual) {
                        residuals.merge(holder, part.fundsDistributed(), Money::plus);
                        heldResidual = heldResidual.plus(part.fundsDistributed());
                    }
                }
            }
        }
        Money all = whole.fundsDistributed().atLeastZero();
        Money residualAll = whole.shareClasses().stream()
                .filter(k -> !fixed.contains(k.id().value()))
                .map(WindUpPaidOut.ShareClass::fundsDistributed)
                .collect(Money.summing());
        values.put(PayoutHolder.OUTSIDE, all.minus(held));
        residuals.put(PayoutHolder.OUTSIDE, residualAll.minus(heldResidual));
    }

    @Builder(toBuilder = true)
    private record HolderShares(
            @SharedMutable("transient read-once parameter record")
            List<PayoutHolder> holders,

            @SharedMutable("transient read-once parameter record")
            List<Ratio> payoutShares,

            @SharedMutable("transient read-once parameter record")
            List<List<FixedClaimShare>> claimShares) {

        private HolderShares {
            requireNonNull(holders);
            requireNonNull(payoutShares);
            requireNonNull(claimShares);
        }
    }

    /**
     * Each holder's value at once: each fixed claim paid as far as the payout goes ({@link #paidFirst}) and shared
     * among its holders by their shares of it, then the rest by payout share, each at the cent by the largest
     * remainder, what the shares given leave the outside holders'.
     */
    private static void atOnce(
            SharesAtDeathRequest request,
            CorporationId corporation,
            WindUpPaidOut whole,
            HolderShares shares,
            Map<PayoutHolder, Money> values,
            Map<PayoutHolder, Money> residuals) {
        var holders = shares.holders();
        var payoutShares = shares.payoutShares();
        var claimShares = shares.claimShares();
        Money all = whole.fundsDistributed().atLeastZero();
        var claims = request.getFixedClaims().stream()
                .filter(claim -> claim.getCorporationId().equals(corporation))
                .toList();
        var paidOnClaims = paidFirst(
                claims.stream().map(c -> c.findRedemptionValue().orElseThrow()).toList(), all);
        Money rest = all.minus(paidOnClaims.stream().collect(Money.summing()));
        for (int k = 0; k < claims.size(); k++) {
            var claim = claims.get(k);
            Money paid = paidOnClaims.get(k);
            var weights = new LinkedHashMap<PayoutHolder, Ratio>();
            for (int i = 0; i < holders.size(); i++) {
                for (var share : claimShares.get(i)) {
                    if (share.getClaimId().equals(claim.getId())) {
                        weights.merge(holders.get(i), share.getShareRatio(), Ratio::plus);
                    }
                }
            }
            sharedWithOutside(paid, weights).forEach((h, part) -> values.merge(h, part, Money::plus));
        }
        var weights = new LinkedHashMap<PayoutHolder, Ratio>();
        for (int i = 0; i < holders.size(); i++) {
            weights.merge(holders.get(i), payoutShares.get(i), Ratio::plus);
        }
        sharedWithOutside(rest, weights).forEach((h, part) -> {
            values.merge(h, part, Money::plus);
            residuals.put(h, part);
        });
    }

    /**
     * The wind-up's lines among the holders by their values and how each one's dividend is known ({@link
     * WindUpPaidOut#parts}): where the classes are the corporate tax calculator's, each holder's dividend on its
     * shares of each class as it splits them; where the payout is one class's (no fixed claim on it), by its payout
     * share of the issued shares; else its own paid-up capital given, or its value's share (a fixed claim's class,
     * docs/roadmap.md).
     */
    private static Map<PayoutHolder, PayoutPart> parts(
            WindUpPaidOut whole,
            List<PayoutHolder> holders,
            List<WindUpPaidOut.Split> splits,
            Map<PayoutHolder, Money> values,
            Map<PayoutHolder, Money> residuals) {
        var windUpHolders = new LinkedHashMap<PayoutHolder, WindUpPaidOut.Holder>();
        for (int i = 0; i < holders.size(); i++) {
            windUpHolders.put(
                    holders.get(i),
                    WindUpPaidOut.Holder.builder()
                            .value(getRequired(values, holders.get(i)))
                            .split(splits.get(i))
                            .build());
        }
        var windUps = whole.parts(windUpHolders, PayoutHolder.OUTSIDE);
        var parts = new LinkedHashMap<PayoutHolder, PayoutPart>();
        windUps.forEach((h, windUp) -> parts.put(
                h,
                PayoutPart.builder()
                        .value(getRequired(values, h))
                        .residual(getRequired(residuals, h))
                        .windUp(windUp)
                        .build()));
        return parts;
    }

    /**
     * What each fixed claim is paid of {@code amount}: its claim, as far as the amount goes; short of their total, the
     * amount shared pro rata to the claims at the cent by the largest remainder. The classes with fixed claims rank
     * equally, nothing in the request ranking them (its corporations statute, as WoundUpClasses pays the classes).
     */
    static List<Money> paidFirst(List<Money> claims, Money amount) {
        Money all = amount.atLeastZero();
        Money total = claims.stream().collect(Money.summing());
        if (!all.isLessThan(total)) {
            return claims;
        }
        var weights = new LinkedHashMap<Integer, WorkingMoney>();
        for (int k = 0; k < claims.size(); k++) {
            weights.put(k, claims.get(k).toWorking());
        }
        var paid = new ArrayList<Money>(Collections.nCopies(claims.size(), Money.ZERO));
        if (total.isPositive()) {
            all.sharedAmongByFigures(weights).forEach(paid::set);
        }
        return paid;
    }

    /**
     * {@code amount} shared by the holders' weights, with the outside holders' beside them (what the weights leave of
     * one, nil at least): the outside holders take their cents as a holder would, a tie after every holder.
     */
    private static Map<PayoutHolder, Money> sharedWithOutside(Money amount, Map<PayoutHolder, Ratio> weights) {
        var shared = new LinkedHashMap<>(amount.sharedByExactShares(weights));
        shared.put(PayoutHolder.OUTSIDE, amount.minus(Money.sum(shared.values())));
        return shared;
    }

    /** The outside holders' part of the corporation's residual shares: what the holdings' leave, nil at least. */
    static Ratio outsideShare(SharesAtDeathRequest request, CorporationId corporation) {
        Ratio share = Ratio.ONE;
        for (var holding : holdings(request, corporation)) {
            share = share.minus(holding.getPayoutRatio());
        }
        for (var other : others(request, corporation)) {
            share = share.minus(other.getPayoutRatio());
        }
        return share.signum() < 0 ? Ratio.ZERO : share;
    }

    private static List<Holding> holdings(SharesAtDeathRequest request, CorporationId corporation) {
        var all = request.getHoldings();
        Holding first = null;
        ArrayList<Holding> many = null;
        for (int i = 0; i < all.size(); i++) {
            var h = all.get(i);
            if (h.getCorporationId().equals(corporation)) {
                if (first == null) {
                    first = h;
                } else {
                    if (many == null) {
                        many = new ArrayList<>(all.size());
                        many.add(first);
                    }
                    many.add(h);
                }
            }
        }
        if (many != null) {
            return many;
        }
        return first == null ? List.of() : List.of(first);
    }

    private static List<OtherHolding> others(SharesAtDeathRequest request, CorporationId corporation) {
        var all = request.getOtherHoldings();
        if (all.isEmpty()) {
            return List.of();
        }
        OtherHolding first = null;
        ArrayList<OtherHolding> many = null;
        for (int i = 0; i < all.size(); i++) {
            var h = all.get(i);
            if (h.getCorporationId().equals(corporation)) {
                if (first == null) {
                    first = h;
                } else {
                    if (many == null) {
                        many = new ArrayList<>(all.size());
                        many.add(first);
                    }
                    many.add(h);
                }
            }
        }
        if (many != null) {
            return many;
        }
        return first == null ? List.of() : List.of(first);
    }
}
