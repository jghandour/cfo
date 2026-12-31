package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * An associated group's members this year (or a corporation alone) and what the request gives of the group before
 * any return is worked: its outside associates, its agreement, and last year's figures its business limit is ground
 * by.
 *
 * @param outside                           the corporations associated with the group that the request doesn't hold,
 *                                          given on one member
 * @param given                             how many members give their percentage of the business limit (Schedule 23)
 * @param overAllocated                     the members' and the outside associates' percentages add to more than 100%
 *                                          (s. 125(3)(b))
 * @param adjustedAggregateInvestmentIncome the group's for the taxation years that ended in the preceding calendar
 *                                          year, its outside associates' with it (s. 125(5.1)(b))
 * @param lastYearsTaxableCapital           the members' for the preceding taxation year, the outside associates' with
 *                                          it
 * @param taxableCapital                    the taxable capital that grinds the group's business limit (s. 125(5.1)(a)
 *                                          C)
 */
@Builder(toBuilder = true)
record AssociatedMembers(
        AssociatedGroup.Key key,
        List<CorporateTaxYear> members,
        @Nullable OutsideAssociates outside,
        int given,
        boolean overAllocated,
        Money adjustedAggregateInvestmentIncome,
        Money lastYearsTaxableCapital,
        Money taxableCapital) {

    AssociatedMembers {
        requireNonNull(key);
        members = List.copyOf(members);
        requireNonNull(adjustedAggregateInvestmentIncome);
        requireNonNull(lastYearsTaxableCapital);
        requireNonNull(taxableCapital);
    }

    static Map<AssociatedGroup.Key, AssociatedMembers> of(Year year, List<CorporateTaxYear> corporations) {
        var byKey = new LinkedHashMap<AssociatedGroup.Key, List<CorporateTaxYear>>();
        corporations.forEach(c -> byKey.computeIfAbsent(AssociatedGroup.key(c), _ -> new ArrayList<>())
                .add(c));
        var groups = new LinkedHashMap<AssociatedGroup.Key, AssociatedMembers>();
        byKey.forEach((key, members) -> groups.put(key, of(year, key, members)));
        return groups;
    }

    private static AssociatedMembers of(Year year, AssociatedGroup.Key key, List<CorporateTaxYear> members) {
        var outside = outsideOf(members).orElse(null);
        Money lastYearsCapital = lastYearsTaxableCapital(members);
        return AssociatedMembers.builder()
                .key(key)
                .members(members)
                .outside(outside)
                .given((int) members.stream()
                        .filter(c -> c.findBusinessLimitShare().isPresent())
                        .count())
                .overAllocated(totalShare(members, outside).compareTo(Rate.ONE) > 0)
                .adjustedAggregateInvestmentIncome(adjustedAggregateInvestmentIncome(year, members))
                .lastYearsTaxableCapital(lastYearsCapital)
                .taxableCapital(taxableCapital(year, key, members, lastYearsCapital))
                .build();
    }

    /**
     * The group's for each member's taxation years that ended in the preceding calendar year, its outside associates'
     * with it (s. 125(5.1)(b) E).
     */
    private static Money adjustedAggregateInvestmentIncome(Year year, List<CorporateTaxYear> members) {
        return AssociatedGroup.sum(members, c -> c.adjustedAggregateInvestmentIncomeOfPrecedingCalendarYear(year))
                .plus(outsideFigure(members, OutsideAssociates::getAdjustedAggregateInvestmentIncome));
    }

    private static Money lastYearsTaxableCapital(List<CorporateTaxYear> members) {
        return AssociatedGroup.sum(members, c -> T2Schedule33.lastYear(c.getOpening()))
                .plus(outsideFigure(members, OutsideAssociates::getTaxableCapital));
    }

    /**
     * The taxable capital that grinds a group's business limit (s. 125(5.1)(a) C): associated with another this year,
     * the group's, each member's for its last taxation year that ended in the preceding calendar year, its outside
     * associates' with it ((iii)); alone, its own for the preceding taxation year ((i)), or for this year when it was
     * associated in that one ((ii)).
     */
    private static Money taxableCapital(
            Year year, AssociatedGroup.Key key, List<CorporateTaxYear> members, Money lastYearsCapital) {
        if (!key.associated()) {
            var alone = members.getFirst();
            return alone.getOpening().isAssociated() ? T2Schedule33.taxableCapital(alone) : lastYearsCapital;
        }
        // The preceding taxation year's is the preceding calendar year's but for a member whose last year ended in
        // this calendar year.
        return members.stream().anyMatch(c -> c.lastYearEndedIn(year))
                ? AssociatedGroup.sum(members, c -> c.taxableCapitalOfPrecedingCalendarYear(year))
                        .plus(outsideFigure(members, OutsideAssociates::getTaxableCapital))
                : lastYearsCapital;
    }

    /** An associated group of which no member gives its percentage: no agreement in the request. */
    boolean unagreed() {
        return key.associated() && given == 0;
    }

    /** An associated group of which some members give their percentage and others don't. */
    boolean partlyAgreed() {
        return key.associated() && given > 0 && given < members.size();
    }

    Optional<OutsideAssociates> findOutside() {
        return Optional.ofNullable(outside);
    }

    /** A member's percentage of the business limit in the group's agreement, nil where it gives none. */
    static Rate share(CorporateTaxYear c) {
        return c.findBusinessLimitShare().orElse(Rate.ZERO);
    }

    /** The outside associates given on one of the corporations. */
    static Optional<OutsideAssociates> outsideOf(List<CorporateTaxYear> corporations) {
        for (var c : corporations) {
            var outside = c.findOutsideAssociates();
            if (outside.isPresent()) {
                return outside;
            }
        }
        return Optional.empty();
    }

    /** One of the outside associates' figures, given on one of the corporations; nil without them. */
    static Money outsideFigure(List<CorporateTaxYear> corporations, Function<OutsideAssociates, Money> figure) {
        return outsideOf(corporations).map(figure).orElse(Money.ZERO);
    }

    private static Rate totalShare(List<CorporateTaxYear> members, @Nullable OutsideAssociates outside) {
        // Outside associates' share not known: none counted, as the members' own left out.
        Rate total =
                outside == null ? Rate.ZERO : outside.findBusinessLimitShare().orElse(Rate.ZERO);
        for (var c : members) {
            total = total.plus(share(c));
        }
        return total;
    }
}
