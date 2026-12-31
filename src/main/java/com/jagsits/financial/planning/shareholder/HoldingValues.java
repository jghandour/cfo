package com.jagsits.financial.planning.shareholder;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.corporation.projector.WindUpLosses;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * What a holder's shares are worth at a year end, valued as a freeze's and the last death's are (each corporation wound
 * up the day after, its payout shared among its shares), the freezes in effect by then among them, and what they cost
 * the holder: a trust's for its deemed disposition (s. 104(4)).
 */
public final class HoldingValues {

    private HoldingValues() {}

    @Builder(toBuilder = true)
    public record Held(Money value, Money costBase) {
        public Held {
            requireNonNull(value);
            requireNonNull(costBase);
        }
    }

    /** Inputs to {@link #of(Inputs)}. */
    @Builder(toBuilder = true)
    public record Inputs(
            CorporateTaxCalculator corporateTax,
            List<Corporation> entered,
            CorporationsYear yearEnd,
            Map<CorporationId, FrozenShares> frozen,
            LawChanges lawChanges,
            WindUpLosses windUpLosses,
            PartyId holder,
            Shareholders shareholders,
            LocalDate day) {

        public Inputs {
            requireNonNull(corporateTax);
            entered = List.copyOf(entered);
            requireNonNull(yearEnd);
            frozen = Maps.copyOf(frozen);
            requireNonNull(lawChanges);
            requireNonNull(windUpLosses);
            requireNonNull(holder);
            requireNonNull(shareholders);
            requireNonNull(day);
        }
    }

    /**
     * Each corporation the holder holds shares of on {@code day}, directly or as a freeze's new holder: the holders on
     * the day (Shareholders), the freezes in effect by it, valued at {@code yearEnd}: the corporations as they stood at
     * a December 31 (CorporationsYear.atYearEnd).
     */
    public static Map<CorporationId, Held> of(Inputs request) {
        var corporateTax = request.corporateTax();
        var entered = request.entered();
        var yearEnd = request.yearEnd();
        var frozen = request.frozen();
        var lawChanges = request.lawChanges();
        var windUpLosses = request.windUpLosses();
        var holder = request.holder();
        var shareholders = request.shareholders();
        var day = request.day();
        var byDay = new LinkedHashMap<CorporationId, FrozenShares>();
        frozen.forEach((id, f) -> {
            if (!f.year().isAfter(Year.from(day))) {
                byDay.put(id, f);
            }
        });
        var inEffect = FrozenShares.on(byDay, entered, shareholders, day);
        var corporations = shareholders.standingOn(shareholders.on(entered, day), day);
        var values = new ShareValues(
                corporateTax,
                corporations,
                yearEnd,
                yearEnd.year().plusYears(1),
                inEffect,
                lawChanges,
                windUpLosses,
                null);
        var held = new LinkedHashMap<CorporationId, Held>();
        for (var corporation : corporations) {
            var freeze = inEffect.get(corporation.getId());
            boolean direct = corporation.getShareholders().stream()
                    .anyMatch(s -> s.getHolderId().equals(holder));
            boolean newShares = freeze != null && freeze.newShares().containsKey(holder);
            if (!direct && !newShares) {
                continue;
            }
            Money cost = corporation.getShareholders().stream()
                    .filter(s -> s.getHolderId().equals(holder))
                    .flatMap(s -> s.getHoldings().stream())
                    .map(Corporation.Holding::getAdjustedCostBase)
                    .collect(Money.summing())
                    .plus(freeze == null ? Money.ZERO : freeze.newCostBases().getOrDefault(holder, Money.ZERO));
            held.put(
                    corporation.getId(),
                    Held.builder()
                            .value(values.valueOf(corporation, holder))
                            .costBase(cost)
                            .build());
        }
        return held;
    }
}
