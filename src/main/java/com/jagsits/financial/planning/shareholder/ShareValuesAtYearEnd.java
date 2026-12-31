package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.corporation.projector.WindUpLosses;
import com.jagsits.financial.planning.corporation.projector.YearEndValues;
import java.time.Year;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The corporations' worth at a closed year's end as the run values their shares (ShareValues): each one's wind-up
 * payout the day after, only where a class is worth more or less than another share next year (Associations.valued);
 * each freeze's frozen shares at their frozen value less what's redeemed, as the run has them as the next year starts
 * (FreezesInRun, as FrozenTosi reads them).
 */
@RequiredArgsConstructor
public final class ShareValuesAtYearEnd implements YearEndValues {

    /**
     * Per-round cache shared between {@link ShareValuesAtYearEnd}, {@link CorporateAttributions}, and
     * {@link FrozenTosi} so each year-end wind-up valuation runs once when the standing corporations and in-effect
     * freezes agree.
     */
    public static final class Cache {

        @Builder
        private record Entry(
                List<Corporation> standing,
                Map<CorporationId, FrozenShares> inEffect,
                WindUpLosses windUpLosses,
                Associations.Worth worth) {

            Entry {
                standing = List.copyOf(standing);
                inEffect = Maps.copyOf(inEffect);
            }
        }

        private final IdentityHashMap<CorporationsYear, Entry> byYear = new IdentityHashMap<>();

        Associations.@Nullable Worth find(
                CorporationsYear last,
                List<Corporation> standing,
                Map<CorporationId, FrozenShares> inEffect,
                WindUpLosses windUpLosses) {
            var entry = byYear.get(last);
            if (entry != null
                    && entry.windUpLosses.equals(windUpLosses)
                    && entry.standing.equals(standing)
                    && entry.inEffect.equals(inEffect)) {
                return entry.worth;
            }
            return null;
        }

        void put(
                CorporationsYear last,
                List<Corporation> standing,
                Map<CorporationId, FrozenShares> inEffect,
                WindUpLosses windUpLosses,
                Associations.Worth worth) {
            byYear.put(
                    last,
                    Entry.builder()
                            .standing(standing)
                            .inEffect(Map.copyOf(inEffect))
                            .windUpLosses(windUpLosses)
                            .worth(worth)
                            .build());
        }
    }

    private final CorporateTaxCalculator corporateTax;
    private final List<Corporation> corporations;
    private final LawChanges lawChanges;
    private final FreezesInRun freezes;
    /** Who holds a freeze's new shares on a day (a trust's distributed from its rollout). */
    private final Shareholders shareholders;
    /**
     * What the corporations paid each taxpayer in a year, once the household's run exists; none while the corporations
     * run apart from it, which they do only where no freeze redeems shares (YearRunner), so nothing reads it.
     */
    private final Supplier<Function<Year, Map<PersonId, Map<CorporationId, Money>>>> paid;

    private final Cache cache;

    public ShareValuesAtYearEnd(
            CorporateTaxCalculator corporateTax,
            List<Corporation> corporations,
            LawChanges lawChanges,
            FreezesInRun freezes,
            Shareholders shareholders,
            Supplier<Function<Year, Map<PersonId, Map<CorporationId, Money>>>> paid) {
        this(corporateTax, corporations, lawChanges, freezes, shareholders, paid, new Cache());
    }

    @Override
    public Associations.Worth of(List<CorporationsYear> filed, WindUpLosses windUpLosses) {
        // The corporations as they stood at the last year's end, valued the day after. Where a taxation year is open
        // at that December 31, they are read only where a class is valued or frozen: one the run doesn't value throws
        // when read, and no worth is asked of it otherwise.
        var last = filed.getLast();
        Year next = last.year().plusYears(1);
        if (!(last.valued().isEmpty() && last.notValued().isEmpty())
                && corporations.stream().noneMatch(c -> c.findFreeze().isPresent() || Associations.valued(c, next))) {
            return Associations.Worth.builder()
                    .paidOut(Map.of())
                    .frozen(Map.of())
                    .build();
        }
        var closed = last.atYearEnd();
        var frozen = corporations.stream().anyMatch(c -> c.findFreeze().isPresent())
                ? freezes.in(
                                next,
                                CorporateAttributions.SoFar.builder()
                                        .corporations(filed)
                                        .paidByCorporations(year -> paid.get().apply(year))
                                        .windUpLosses(windUpLosses)
                                        .build())
                        .frozen()
                : Map.<CorporationId, FrozenShares>of();
        // Its new shares' subscriptions are paid-up capital in the wind-up from the year the freeze takes effect.
        var inEffect = new LinkedHashMap<CorporationId, FrozenShares>();
        var frozenValues = new LinkedHashMap<CorporationId, Money>();
        frozen.forEach((id, f) -> {
            if (!f.year().isAfter(closed.year())) {
                inEffect.put(id, f);
            }
            if (!f.year().isAfter(next)) {
                frozenValues.put(id, f.value());
            }
        });
        var standing = shareholders.standingOn(shareholders.woundUpBy(corporations, next.atDay(1)), next.atDay(1));
        var inEffectOn = FrozenShares.on(inEffect, corporations, shareholders, next.atDay(1));
        var cached = cache.find(last, standing, inEffectOn, windUpLosses);
        if (cached != null) {
            return cached.frozen().equals(frozenValues)
                    ? cached
                    : Associations.Worth.builder()
                            .paidOut(cached.paidOut())
                            .frozen(frozenValues)
                            .build();
        }
        // Wound up the day after, its holders those then: a holder wound up into its parent before, the parent.
        var values = new ShareValues(corporateTax, standing, closed, next, inEffectOn, lawChanges, windUpLosses, null);
        var paidOut = new LinkedHashMap<CorporationId, Money>();
        corporations.stream()
                .filter(c -> closed.corporations().containsKey(c.getId())
                        && !shareholders.closedBefore(c.getId(), next.atDay(1))
                        && Associations.valued(c, next))
                .forEach(c -> paidOut.put(c.getId(), values.windUp(c).fundsDistributed()));
        var worth = Associations.Worth.builder()
                .paidOut(paidOut)
                .frozen(frozenValues)
                .build();
        cache.put(last, standing, inEffectOn, windUpLosses, worth);
        return worth;
    }
}
