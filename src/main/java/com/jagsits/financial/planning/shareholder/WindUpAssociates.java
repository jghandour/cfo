package com.jagsits.financial.planning.shareholder;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.NextYear;
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.OutsideAssociates;
import com.jagsits.financial.corporate.tax.T2Schedule33;
import com.jagsits.financial.estate.SharesAtDeathCalculator;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The corporations the wind-ups' year is associated with that its request doesn't hold (s. 125(3), (5.1)): the
 * members of each named group of the wind-ups' year (s. 256(1)).
 *
 * @param members  the groups' members, each named by its group in the wind-ups' year
 * @param openings each member's opening for the wind-ups' year: its figures for its last taxation year ending in the
 *     preceding calendar year (s. 125(5.1)(a)(iii), (b))
 * @param shares   each member's percentage of its group's business limit in the wind-ups' year's agreement (s.
 *     125(3)); none: not known (no agreement filed for it), sent left out
 * @param ranYear  when built by {@link #ranTo}, the calendar year of the ran request (so a second taxation year ending
 *     in it reads its {@code opening.precedingCalendarYear} for s. 125(5.1)); none for {@link #dayAfter}
 */
@Builder(toBuilder = true)
record WindUpAssociates(
        List<CorporateTaxYear> members,
        Map<CorporationId, Opening> openings,
        Map<CorporationId, Rate> shares,
        @Nullable Year ranYear) {

    WindUpAssociates {
        members = List.copyOf(members);
        openings = Map.copyOf(openings);
        shares = Map.copyOf(shares);
    }

    /**
     * Wound up the day after the year: its request's corporations that carry on into the wind-ups' year (one closing in
     * the year has no taxation year in it, so isn't associated with them at any time in it, s. 125(5.1)), each named by
     * its group in the wind-ups' year ({@code year} as the caller regrouped it) and opening it with the year's next
     * opening (its figures for the year just closed); no agreement is filed for the wind-ups' year (s. 125(3)).
     */
    static WindUpAssociates dayAfter(List<CorporateTaxYear> year, Map<CorporationId, Opening> nextOpenings) {
        return builder()
                .members(year.stream()
                        .filter(c -> !c.findNextYear().map(NextYear::isCloses).orElse(false))
                        .toList())
                .openings(nextOpenings)
                .shares(Map.of())
                .build();
    }

    /**
     * Wound up in the year as run to the wind-up day (or immediately before the deaths): its request's members, each
     * with its own opening (or {@code opening.precedingCalendarYear} for a second taxation year ending in the calendar
     * year), and their part of the calendar year's agreement as filed (Schedule 23, s. 125(3)). One closing in the year
     * was associated with them at some time in it (s. 125(5.1)(b)), so counts; the request names no group for one
     * closed before it.
     */
    static WindUpAssociates ranTo(CorporateTaxRequest ran, Map<CorporationId, Rate> filedShares) {
        var openings = new LinkedHashMap<CorporationId, Opening>();
        ran.getCorporations().forEach(c -> openings.put(c.getId(), c.getOpening()));
        return builder()
                .members(ran.getCorporations())
                .openings(openings)
                .shares(filedShares)
                .ranYear(ran.getYear())
                .build();
    }

    /**
     * The wind-ups' years, each named group's members the request doesn't hold given on its first member: their part
     * of the agreement, and their adjusted aggregate investment income and taxable capital for their last years, which
     * the grinds add.
     */
    List<CorporateTaxYear> given(Collection<CorporateTaxYear> group) {
        var held = new HashSet<CorporationId>();
        group.forEach(c -> held.add(c.getId()));
        var years = new ArrayList<CorporateTaxYear>();
        var given = new HashSet<String>();
        for (var c : group) {
            var name = c.getAssociatedGroup();
            if (name == null || !given.add(name)) {
                years.add(c);
                continue;
            }
            var outside = members.stream()
                    .filter(o -> name.equals(o.getAssociatedGroup()) && !held.contains(o.getId()))
                    .toList();
            years.add(
                    outside.isEmpty()
                            ? c
                            : c.toBuilder().outsideAssociates(of(outside)).build());
        }
        return years;
    }

    /**
     * The members of the named groups that the shares at death request doesn't hold, each as its {@code
     * outsideAssociates[]} entry with the figures {@link #given} adds: the calculator adds the request's own members
     * outside each filed group from their years.
     */
    List<SharesAtDeathCalculator.OutsideAssociate> outside(Collection<CorporateTaxYear> request) {
        var held = new HashSet<CorporationId>();
        var groups = new HashSet<String>();
        request.forEach(c -> {
            held.add(c.getId());
            if (c.getAssociatedGroup() != null) {
                groups.add(c.getAssociatedGroup());
            }
        });
        return members.stream()
                .filter(o -> o.getAssociatedGroup() != null
                        && groups.contains(o.getAssociatedGroup())
                        && !held.contains(o.getId()))
                .map(o -> SharesAtDeathCalculator.OutsideAssociate.builder()
                        .corporationId(o.getId())
                        .associatedGroup(o.getAssociatedGroup())
                        .businessLimitShare(shares.get(o.getId()))
                        .adjustedAggregateInvestmentIncome(aaiiOf(o))
                        .taxableCapital(taxableCapitalOf(o))
                        .build())
                .toList();
    }

    private OutsideAssociates of(List<CorporateTaxYear> outside) {
        return OutsideAssociates.builder()
                .businessLimitShare(OutsideAssociates.totalShare(
                        outside.stream().map(o -> Optional.ofNullable(shares.get(o.getId())))))
                .adjustedAggregateInvestmentIncome(
                        outside.stream().map(this::aaiiOf).collect(Money.summing()))
                .taxableCapital(outside.stream().map(this::taxableCapitalOf).collect(Money.summing()))
                .build();
    }

    private Money aaiiOf(CorporateTaxYear member) {
        if (ranYear != null) {
            return member.adjustedAggregateInvestmentIncomeOfPrecedingCalendarYear(ranYear);
        }
        return opening(member).adjustedAggregateInvestmentIncomeOfItsCalendarYear();
    }

    private Money taxableCapitalOf(CorporateTaxYear member) {
        if (ranYear != null) {
            return member.taxableCapitalOfPrecedingCalendarYear(ranYear);
        }
        return taxableCapital(opening(member));
    }

    private Opening opening(CorporateTaxYear member) {
        return getRequired(openings, member.getId());
    }

    private static Money taxableCapital(Opening opening) {
        return opening.findBalanceSheet()
                .map(b -> T2Schedule33.of(b).taxableCapitalEmployedInCanada())
                .orElse(opening.getTaxableCapital());
    }
}
