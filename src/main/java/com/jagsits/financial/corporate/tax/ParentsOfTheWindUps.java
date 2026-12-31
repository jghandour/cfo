package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.affiliation.WindingUpIntoParent;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.validation.ValidationError;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Each wind-up's parent under s. 88(1), as its shares immediately before the winding-up give it ({@link
 * WindingUpIntoParent}): its holders in the request and outside it, each holder's persons not at arm's length then,
 * ids compared by their values (a request's ids don't say what kind each names). What needs the parent found is
 * refused here, once the request is valid.
 */
final class ParentsOfTheWindUps {

    /** The corporation winding up, whose id the test doesn't read. */
    private static final CorporationId SUBSIDIARY = CorporationId.of("subsidiary");

    private static final BigDecimal NINETY_PERCENT = new BigDecimal("0.9");

    private ParentsOfTheWindUps() {}

    /** The corporation in the request the wind-up's shares make its parent; none: s. 84(2) applies. */
    static Optional<CorporationId> parent(WindUpYear windUp) {
        if (windUp.getShareholders().isEmpty()) {
            return Optional.empty();
        }
        return found(windUp).filter(p -> holds(windUp, p));
    }

    /** Whether the corporation's wind-up in the request makes {@code parent}, one of its shareholders, its parent. */
    static boolean windsUpInto(CorporateTaxYear subsidiary, CorporationId parent) {
        return subsidiary
                .findWindUp()
                .filter(w -> holds(w, parent))
                .flatMap(ParentsOfTheWindUps::parent)
                .filter(parent::equals)
                .isPresent();
    }

    /** Whether {@code holder} is the parent the subsidiary's own wind-up in the request gives. */
    static boolean parentOf(CorporationId holder, Subsidiary subsidiary, List<CorporateTaxYear> all) {
        var id = subsidiary.getCorporationId();
        for (var c : all) {
            if (c.getId().equals(id)) {
                return windsUpInto(c, holder);
            }
        }
        return false;
    }

    private static boolean holds(WindUpYear windUp, CorporationId holder) {
        for (var h : windUp.getShareholders()) {
            if (h.getCorporationId().equals(holder)) {
                return true;
            }
        }
        return false;
    }

    /**
     * What the parents found refuse: a corporation outside the request holding 90% of each class (its parent isn't
     * modelled); a distribution on the winding-up with no parent; a subsidiary distributing on the winding-up, or its
     * property, to a corporation its shares don't make its parent; a holder of a subsidiary whose wind-up gives its
     * share classes but doesn't list it (its part would be paid beside the classes' split of the whole).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    static List<ValidationError> refused(CorporateTaxRequest request) {
        var errors = new ArrayList<ValidationError>();
        var all = request.getCorporations();
        for (int i = 0; i < all.size(); i++) {
            var c = all.get(i);
            if (c.findWindUp().isEmpty()) {
                continue;
            }
            var windUp = c.getWindUp();
            String at = "corporations[" + i + "].windUp";
            var found = found(windUp);
            var others = windUp.getOtherShareholders();
            for (int j = 0; j < others.size(); j++) {
                var other = others.get(j);
                if (found.isPresent()
                        && found.get().value().equals(other.getHolderId().value())) {
                    errors.add(ValidationError.of(
                            at + ".otherShareholders[" + j + "]",
                            "must not hold 90% of each class: a parent outside the request isn't modelled (s. 88(1))"));
                }
            }
            if (windUp.isDistributedOnWindingUp() && parent(windUp).isEmpty()) {
                errors.add(ValidationError.of(
                        at + ".distributedOnWindingUp",
                        "must be false: its shares give no parent it winds up into (s. 88(1))"));
            }
            var subsidiaries = windUp.getSubsidiaries();
            for (int j = 0; j < subsidiaries.size(); j++) {
                var subsidiary = subsidiaries.get(j);
                var own = all.stream()
                        .filter(s -> s.getId().equals(subsidiary.getCorporationId()))
                        .findFirst()
                        .flatMap(CorporateTaxYear::findWindUp);
                if (own.isPresent()
                        && !own.get().getShareClasses().isEmpty()
                        && !own.get().listsByClass(c.getId())) {
                    errors.add(ValidationError.of(
                            at + ".subsidiaries[" + j + "]",
                            "must be among the subsidiary's wind-up's shareholders: it gives its share classes, among"
                                    + " whose holders what it pays out is split (s. 84(2))"));
                }
                if (own.isPresent() && own.get().listsByClass(c.getId())) {
                    errors.addAll(givenBesideItsHoldings(at + ".subsidiaries[" + j + "]", subsidiary));
                }
                if (own.isEmpty() || parentOf(c.getId(), subsidiary, all)) {
                    continue;
                }
                if (subsidiary.isPropertyDistributed()) {
                    errors.add(ValidationError.of(
                            at + ".subsidiaries[" + j + "].propertyDistributed",
                            "must be false: the subsidiary's shares give it another parent, or none (s. 88(1))"));
                } else if (own.get().isDistributedOnWindingUp()) {
                    errors.add(ValidationError.of(
                            at + ".subsidiaries[" + j + "]",
                            "must be its parent's: the subsidiary distributes all it has on the winding-up to its parent"
                                    + " (s. 88(1); what another holder receives isn't modelled)"));
                }
            }
        }
        return errors;
    }

    /**
     * Where the subsidiary's own wind-up lists the parent by class, its holdings there are the shares the parent gives
     * up, each class its own property (s. 54 "proceeds of disposition" (j), s. 112(3)), and its part of the payout their
     * classes' (s. 84(2)): the entry's sharesAdjustedCostBase, sharesPaidUpCapital, dividendsReceived and holdings, and its payoutShare but
     * for its property distributed (s. 88(1)), are theirs, so refused given (one fact in one place;
     * {@link #withListedHoldings} takes them from there).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
    private static List<ValidationError> givenBesideItsHoldings(String at, Subsidiary subsidiary) {
        var errors = new ArrayList<ValidationError>();
        String why = "must be left out: the parent's holdings on the subsidiary's wind-up, by class, give it";
        if (subsidiary.findSharesAdjustedCostBase().isPresent()) {
            errors.add(ValidationError.of(at + ".sharesAdjustedCostBase", why + " (s. 54, 112(3))"));
        }
        if (!subsidiary.getDividendsReceived().equals(Money.ZERO)) {
            errors.add(ValidationError.of(at + ".dividendsReceived", why + " (s. 112(3))"));
        }
        if (subsidiary.findSharesPaidUpCapital().isPresent()) {
            errors.add(
                    ValidationError.of(at + ".sharesPaidUpCapital", why + " (s. 89(1), each class's by its shares)"));
        }
        if (!subsidiary.getHoldings().isEmpty()) {
            errors.add(ValidationError.of(at + ".holdings", why + " (s. 112(3.01))"));
        }
        if (!subsidiary.isPropertyDistributed()) {
            if (subsidiary.findPayoutShare().isPresent()) {
                errors.add(ValidationError.of(at + ".payoutShare", why + " (s. 84(2))"));
            }
            if (subsidiary.findShares().isPresent()) {
                errors.add(ValidationError.of(at + ".shares", why + " (s. 84(2))"));
            }
            if (subsidiary.findIssuedShares().isPresent()) {
                errors.add(ValidationError.of(at + ".issuedShares", why + " (s. 84(2))"));
            }
        }
        return errors;
    }

    /**
     * The corporations with each subsidiary entry whose subsidiary's own wind-up lists the parent by class taking its
     * cost base of the shares and the dividends received on them from those holdings: their adjusted cost bases' sum,
     * and their dividends' (s. 54, 112(3)); the others as given.
     */
    static List<CorporateTaxYear> withListedHoldings(List<CorporateTaxYear> all) {
        return anyListed(all) ? applyListedHoldings(all) : all;
    }

    /** {@link #withListedHoldings(List)} of the request's corporations. */
    static CorporateTaxRequest withListedHoldings(CorporateTaxRequest request) {
        var all = request.getCorporations();
        return anyListed(all) ? request.withCorporations(applyListedHoldings(all)) : request;
    }

    private static List<CorporateTaxYear> applyListedHoldings(List<CorporateTaxYear> all) {
        var listed = new ArrayList<CorporateTaxYear>(all.size());
        for (var c : all) {
            var windUp = c.findWindUp();
            if (windUp.isEmpty() || windUp.get().getSubsidiaries().isEmpty()) {
                listed.add(c);
                continue;
            }
            var subsidiaries = new ArrayList<Subsidiary>();
            for (var subsidiary : windUp.get().getSubsidiaries()) {
                var holdings = listedHoldings(c.getId(), subsidiary, all);
                subsidiaries.add(
                        holdings.isEmpty()
                                ? subsidiary
                                : subsidiary.toBuilder()
                                        .sharesAdjustedCostBase(holdings.stream()
                                                .map(WindUpYear.Holding::getAdjustedCostBase)
                                                .collect(Money.summing()))
                                        .dividendsReceived(holdings.stream()
                                                .map(h -> h.getDividendsReceived()
                                                        .plus(h.getDividends().stream()
                                                                .map(DividendOnShares::getAmount)
                                                                .collect(Money.summing())))
                                                .collect(Money.summing()))
                                        .build());
            }
            listed.add(c.withWindUp(windUp.get().withSubsidiaries(subsidiaries)));
        }
        return listed;
    }

    private static boolean anyListed(List<CorporateTaxYear> all) {
        for (var c : all) {
            var windUp = c.findWindUp().orElse(null);
            if (windUp == null) {
                continue;
            }
            var parent = c.getId();
            for (var s : windUp.getSubsidiaries()) {
                if (hasListedHoldings(parent, s, all)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasListedHoldings(CorporationId parent, Subsidiary subsidiary, List<CorporateTaxYear> all) {
        var id = subsidiary.getCorporationId();
        for (var s : all) {
            if (!s.getId().equals(id)) {
                continue;
            }
            var windUp = s.findWindUp().orElse(null);
            if (windUp == null || !windUp.listsByClass(parent)) {
                return false;
            }
            for (var h : windUp.getShareholders()) {
                if (h.getCorporationId().equals(parent) && !h.getHoldings().isEmpty()) {
                    return true;
                }
            }
            return false;
        }
        return false;
    }

    /** The parent's holdings on the subsidiary's own wind-up, where it lists the parent by class; else none. */
    static List<WindUpYear.Holding> listedHoldings(
            CorporationId parent, Subsidiary subsidiary, List<CorporateTaxYear> all) {
        var id = subsidiary.getCorporationId();
        for (var s : all) {
            if (!s.getId().equals(id)) {
                continue;
            }
            var windUp = s.findWindUp().orElse(null);
            if (windUp == null || !windUp.listsByClass(parent)) {
                return List.of();
            }
            var holdings = new ArrayList<WindUpYear.Holding>();
            for (var h : windUp.getShareholders()) {
                if (h.getCorporationId().equals(parent)) {
                    holdings.addAll(h.getHoldings());
                }
            }
            return holdings;
        }
        return List.of();
    }

    /**
     * Its shares immediately before the winding-up, as s. 112(3.01)(a) reads them: each class's issued shares (s. 84(2),
     * B2's) and who holds them, in the request and outside it; the shares no one listed holds held at arm's length.
     */
    static Shareholdings sharesImmediatelyBefore(WindUpYear windUp) {
        var held = new ArrayList<Shareholding>();
        for (var h : windUp.getShareholders()) {
            h.getHoldings().forEach(x -> held.add(holding(h.getCorporationId(), x.getShareClassId(), x.getShares())));
        }
        for (var h : windUp.getOtherShareholders()) {
            PartyId holder = typed(h);
            h.getHoldings().forEach(x -> held.add(holding(holder, x.getShareClassId(), x.getShares())));
        }
        var shareClasses = windUp.getShareClasses().stream()
                .map(k -> ShareClass.builder()
                        .id(k.getId())
                        .issuedShares(windUp.issuedShares(k))
                        .build())
                .toList();
        return Shareholdings.builder()
                .corporationId(SUBSIDIARY)
                .shareClasses(shareClasses)
                .shareholders(held)
                .build();
    }

    /**
     * The holder the wind-up's shares make its parent, in the request or outside it: 90% of the issued shares of each
     * class (B2's, not only those the holders listed hold).
     */
    private static Optional<CorporationId> found(WindUpYear windUp) {
        var shareholders = windUp.getShareholders();
        var others = windUp.getOtherShareholders();
        if (shareholders.isEmpty() && others.isEmpty()) {
            return Optional.empty();
        }
        if (shareholders.size() == 1 && others.isEmpty()) {
            var only = shareholders.getFirst();
            var holdings = only.getHoldings();
            if (holdings.isEmpty()) {
                return Optional.empty();
            }
            for (var k : windUp.getShareClasses()) {
                BigDecimal owned = BigDecimal.ZERO;
                var classId = k.getId();
                for (int i = 0; i < holdings.size(); i++) {
                    var h = holdings.get(i);
                    if (h.getShareClassId().equals(classId)) {
                        owned = owned.add(h.getShares());
                    }
                }
                if (owned.compareTo(windUp.issuedShares(k).multiply(NINETY_PERCENT)) < 0) {
                    return Optional.empty();
                }
            }
            return Optional.of(only.getCorporationId());
        }
        var holders = new LinkedHashMap<String, PartyId>();
        shareholders.forEach(h -> holders.put(h.getCorporationId().value(), h.getCorporationId()));
        others.forEach(h -> {
            PartyId holder = typed(h);
            holders.putIfAbsent(holder.value(), holder);
        });
        Map<CorporationId, Collection<PartyId>> notAtArmsLength = new LinkedHashMap<>();
        shareholders.forEach(h -> notAtArmsLength.put(
                h.getCorporationId(),
                h.getNotAtArmsLengthPersons().stream()
                        .map(p -> holders.get(p.value()))
                        .filter(Objects::nonNull)
                        .toList()));
        return WindingUpIntoParent.parent(
                sharesImmediatelyBefore(windUp), c -> notAtArmsLength.getOrDefault(c, List.of()));
    }

    private static PartyId typed(WindUpYear.OtherShareholder h) {
        String value = h.getHolderId().value();
        return switch (h.getKind()) {
            case INDIVIDUAL -> PersonId.of(value);
            case TRUST -> TrustId.of(value);
            case CORPORATION -> CorporationId.of(value);
        };
    }

    private static Shareholding holding(PartyId holder, ShareClassId shareClass, BigDecimal shares) {
        return Shareholding.builder()
                .holderId(holder)
                .shareClassId(shareClass)
                .shares(shares)
                .build();
    }
}
