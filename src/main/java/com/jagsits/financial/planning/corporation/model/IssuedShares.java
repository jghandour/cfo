package com.jagsits.financial.planning.corporation.model;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.corporate.tax.WindUpYear;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * A plan corporation's shares as the calculators' s. 88(1) and 112(3.01) tests read them: the holdings as entered, each
 * class's issued shares those its shareholders hold, or one class of one share a shareholder when none are entered.
 */
public final class IssuedShares {

    /** The one class of shares taken where none are entered. */
    public static final ShareClassId ONE_CLASS = ShareClassId.of("shares");

    private static final ShareClassId FREEZE_NEW_SHARES = ShareClassId.of("new-shares");

    private IssuedShares() {}

    public static Shareholdings of(CorporationId corporation, List<Corporation.Shareholder> shareholders) {
        var byClass = new LinkedHashMap<ShareClassId, Map<PartyId, BigDecimal>>();
        boolean entered = shareholders.stream().anyMatch(h -> !h.getHoldings().isEmpty());
        for (var shareholder : shareholders) {
            if (!entered) {
                byClass.computeIfAbsent(ONE_CLASS, _ -> new LinkedHashMap<>())
                        .merge(shareholder.getHolderId(), BigDecimal.ONE, BigDecimal::add);
            }
            for (var holding : shareholder.getHoldings()) {
                byClass.computeIfAbsent(holding.getShareClassId(), _ -> new LinkedHashMap<>())
                        .merge(shareholder.getHolderId(), holding.getShares(), BigDecimal::add);
            }
        }
        var shareClasses = new ArrayList<ShareClass>(byClass.size());
        var holders = new ArrayList<Shareholding>();
        byClass.forEach((id, held) -> {
            shareClasses.add(ShareClass.builder()
                    .id(id)
                    .issuedShares(held.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add))
                    .build());
            held.forEach((holder, n) -> holders.add(Shareholding.builder()
                    .holderId(holder)
                    .shareClassId(id)
                    .shares(n)
                    .build()));
        });
        return Shareholdings.builder()
                .corporationId(corporation)
                .shareClasses(shareClasses)
                .shareholders(holders)
                .build();
    }

    /**
     * A closing corporation's shareholdings immediately before its winding-up on {@code day} (s. 88(1)): earlier
     * windings-up applied ({@link Shareholders#woundUpBy}), and a freeze's new growth shares included where a freeze is
     * in effect by the day before.
     */
    public static Shareholdings atClosing(Corporation subsidiary, Shareholders shareholders, LocalDate day) {
        LocalDate before = day.minusDays(1);
        var woundUp = shareholders.woundUpBy(List.of(subsidiary), day).getFirst();
        var base = of(subsidiary.getId(), woundUp.getShareholders());
        if (subsidiary
                .findFreeze()
                .filter(f -> !f.getYear().isAfter(Year.from(before)))
                .isEmpty()) {
            return base;
        }
        var newShares = shareholders.newShares(subsidiary, before);
        if (newShares.isEmpty()) {
            return base;
        }
        BigDecimal total = newShares.values().stream()
                .map(Corporation.Freeze.NewShares::getShares)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        ShareClassId newClassId = freezeNewSharesId(base);
        var shareClasses = new ArrayList<>(base.getShareClasses());
        shareClasses.add(ShareClass.builder().id(newClassId).issuedShares(total).build());
        var holders = new ArrayList<>(base.getShareholders());
        newShares.forEach((holder, s) -> holders.add(Shareholding.builder()
                .holderId(holder)
                .shareClassId(newClassId)
                .shares(s.getShares())
                .build()));
        return base.toBuilder().shareClasses(shareClasses).shareholders(holders).build();
    }

    private static ShareClassId freezeNewSharesId(Shareholdings base) {
        var existing = new HashSet<ShareClassId>();
        base.getShareClasses().forEach(k -> existing.add(k.getId()));
        if (!existing.contains(FREEZE_NEW_SHARES)) {
            return FREEZE_NEW_SHARES;
        }
        for (int i = 2; ; i++) {
            ShareClassId candidate = ShareClassId.of(FREEZE_NEW_SHARES.value() + "-" + i);
            if (!existing.contains(candidate)) {
                return candidate;
            }
        }
    }

    /**
     * For each corporate holder in {@code shares}, the other listed holders it did not deal with at arm's length
     * immediately before a closing on {@code day} (the day before, s. 251(1)(a), (b)).
     */
    public static Map<CorporationId, List<PartyId>> notAtArmsLengthAtClosing(
            Shareholdings shares, Associations associations, LocalDate day) {
        LocalDate before = day.minusDays(1);
        var holders = new LinkedHashSet<PartyId>();
        shares.getShareholders().forEach(h -> holders.add(h.getHolderId()));
        var result = new LinkedHashMap<CorporationId, List<PartyId>>();
        for (PartyId holder : holders) {
            holder.findCorporation().ifPresent(corporation -> {
                var others = associations.notAtArmsLengthPersonsOn(corporation, before).stream()
                        .filter(p -> !p.equals(corporation) && holders.contains(p))
                        .distinct()
                        .toList();
                if (!others.isEmpty()) {
                    result.put(corporation, others);
                }
            });
        }
        return result;
    }

    /**
     * Its wind-up classes as a freeze's are added beside them: each class's right to the remaining property on
     * dissolution as the wind-up resolves it without the freeze, written on it, so that the freeze's growth shares, which
     * have it (the growth is theirs), change no one else's.
     */
    public static List<WindUpYear.ClassOfShares> windUpClassesBesideAFreeze(Corporation c) {
        return WindUpYear.builder()
                .cash(Money.ZERO)
                .shareClasses(windUpClasses(c))
                .build()
                .shareClassesWithRemainingProperty();
    }

    /**
     * Its classes as a wind-up of it takes them (s. 84(2)): each class with shares issued, its issued shares those
     * every shareholder holds, its paid-up capital, stated capital account (where apart from it), redemption value and
     * right to the remaining property; where none are entered, the one class, with all the paid-up capital and stated
     * capital; where it has no shareholders, its classes with nothing issued given (its shares as one).
     */
    public static List<WindUpYear.ClassOfShares> windUpClasses(Corporation c) {
        var issued = new LinkedHashMap<ShareClassId, BigDecimal>();
        of(c.getId(), c.getShareholders()).getShareClasses().forEach(k -> issued.put(k.getId(), k.getIssuedShares()));
        var classes = new ArrayList<WindUpYear.ClassOfShares>();
        if (issued.containsKey(ONE_CLASS)) {
            classes.add(WindUpYear.ClassOfShares.builder()
                    .id(ONE_CLASS)
                    .issuedShares(issued.get(ONE_CLASS))
                    .paidUpCapital(c.paidUpCapital())
                    .statedCapital(statedCapitalApart(c.statedCapital(), c.paidUpCapital()))
                    .build());
            return classes;
        }
        for (var k : c.getShareClasses()) {
            var n = issued.get(k.getId());
            if (issued.isEmpty() || n != null) {
                classes.add(WindUpYear.ClassOfShares.builder()
                        .id(k.getId())
                        .issuedShares(n)
                        .paidUpCapital(k.getPaidUpCapital())
                        .statedCapital(k.findStatedCapital().orElse(null))
                        .redemptionValue(k.findFixedValue().orElse(null))
                        .remainingProperty(k.findRemainingProperty().orElse(null))
                        .build());
            }
        }
        return classes;
    }

    /**
     * A wind-up class's stated capital account as the calculators take it: none where it's the class's paid-up
     * capital, which they default to.
     */
    public static @Nullable Money statedCapitalApart(Money statedCapital, Money paidUpCapital) {
        return statedCapital.equals(paidUpCapital) ? null : statedCapital;
    }
}
