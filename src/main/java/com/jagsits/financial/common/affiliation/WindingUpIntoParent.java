package com.jagsits.financial.common.affiliation;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.ShareClassId;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * The parent a subsidiary winds up into under s. 88(1), (1.1) and (1.2): another corporation that owns not less than
 * 90% of the issued shares of each class immediately before the winding-up, every share it doesn't own then owned by
 * persons it deals with at arm's length. Shares of a class no listed holder holds are taken as held at arm's length;
 * with no holdings, there's no parent. Both are taken to be taxable Canadian corporations.
 */
public final class WindingUpIntoParent {

    private static final BigDecimal NINETY_PERCENT = new BigDecimal("0.9");

    private WindingUpIntoParent() {}

    /**
     * Of the subsidiary's shares immediately before the winding-up, the parent, if one meets s. 88(1).
     *
     * @param notAtArmsLengthPersons a candidate's persons it doesn't deal with at arm's length then (s. 251(1))
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1)", name = "Winding-up")
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.1)", name = "Non-capital losses, etc., of subsidiary")
    @Statute(act = Act.INCOME_TAX_ACT, section = "88(1.2)", name = "Net capital losses of subsidiary")
    public static Optional<CorporationId> parent(
            Shareholdings subsidiary, Function<CorporationId, Collection<PartyId>> notAtArmsLengthPersons) {
        var shareholders = subsidiary.getShareholders();
        boolean anyCorp = false;
        for (int i = 0; i < shareholders.size(); i++) {
            if (shareholders.get(i).getHolderId().findCorporation().isPresent()) {
                anyCorp = true;
                break;
            }
        }
        if (!anyCorp) {
            return Optional.empty();
        }
        var owned = new LinkedHashMap<PartyId, Map<ShareClassId, BigDecimal>>();
        for (int i = 0; i < shareholders.size(); i++) {
            var h = shareholders.get(i);
            owned.computeIfAbsent(h.getHolderId(), _ -> new HashMap<>())
                    .merge(h.getShareClassId(), h.getShares(), BigDecimal::add);
        }
        for (var entry : owned.entrySet()) {
            var corp = entry.getKey().findCorporation();
            if (corp.isEmpty()) {
                continue;
            }
            var c = corp.get();
            if (ownsNinetyPercentOfEachClass(subsidiary, entry.getValue())) {
                return othersAtArmsLength(owned.keySet(), c, notAtArmsLengthPersons.apply(c))
                        ? Optional.of(c)
                        : Optional.empty();
            }
        }
        return Optional.empty();
    }

    private static boolean ownsNinetyPercentOfEachClass(Shareholdings subsidiary, Map<ShareClassId, BigDecimal> owned) {
        for (var k : subsidiary.getShareClasses()) {
            if (owned.getOrDefault(k.getId(), BigDecimal.ZERO)
                            .compareTo(k.getIssuedShares().multiply(NINETY_PERCENT))
                    < 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean othersAtArmsLength(
            Collection<PartyId> holders, CorporationId parent, Collection<PartyId> notAtArmsLength) {
        for (var h : holders) {
            if (!h.equals(parent) && notAtArmsLength.contains(h)) {
                return false;
            }
        }
        return true;
    }
}
