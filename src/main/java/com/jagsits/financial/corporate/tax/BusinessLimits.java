package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Each corporation's business limit for the year (T2 lines 410 to 428): $500,000 alone, or what its associated group's
 * agreement allocates it of that (s. 125(2), (3); Schedule 23), less what it assigns (s. 125(3.1), (3.2)), for a later
 * taxation year ending in the calendar year no more than its first one's limit less what that one assigned (s.
 * 125(5)(a)), by its days in a year under 51 weeks (s. 125(5)(b)), ground by the group's adjusted aggregate investment
 * income or taxable capital for the years that ended in the preceding calendar year (s. 125(5.1)). A member giving no
 * percentage has none (s. 125(2)); the electing calculator writes a group's agreement where no member gives one
 * ({@link LeastTaxAgreement}, or {@link #largestIncomeFirst}). The province's the same way on its own limit, by the
 * same percentages.
 */
final class BusinessLimits {

    private static final long DAYS_IN_YEAR = 365;

    /** Schedule 23 column 5: a percentage to two decimals, so a fraction to four. */
    private static final int COLUMN_5_SCALE = 4;

    private BusinessLimits() {}

    /**
     * @param federal    line 428: what the small business deduction is on
     * @param provincial the province's, the corporation's share of its group's
     * @param provincialShare the province's before its business income caps it, less what it assigns (the subtotal
     *                   the province's form shows whatever the income: ProvincialCorporateTax.BusinessLimit)
     */
    @Builder(toBuilder = true)
    record Assigned(
            Money federal, Money provincial, ProvincialCorporateTax.BusinessLimit provincialShare, Lines lines) {

        Assigned {
            requireNonNull(federal);
            requireNonNull(provincial);
            requireNonNull(provincialShare);
            requireNonNull(lines);
        }
    }

    /** T2 page 4's business limit and its reductions, with Schedule 23's columns for an associated corporation. */
    @Builder(toBuilder = true)
    public record Lines(
            @FormLine(form = Form.T2, line = "410", name = "Business limit", precision = Precision.DOLLARS)
            Money businessLimit,

            @FormLine(form = Form.T2, line = "415", name = "Large corporation amount", precision = Precision.DOLLARS)
            Money largeCorporationAmount,

            @FormLine(
                    form = Form.T2,
                    line = "E",
                    name = "Taxable capital business limit reduction",
                    precision = Precision.DOLLARS)
            Money taxableCapitalReduction,

            @FormLine(
                    form = Form.T2,
                    line = "417",
                    name = "Adjusted aggregate investment income from Schedule 7",
                    precision = Precision.DOLLARS)
            Money adjustedAggregateInvestmentIncome,

            @FormLine(
                    form = Form.T2,
                    line = "F",
                    name = "Adjusted aggregate investment income over $50,000",
                    precision = Precision.DOLLARS)
            Money adjustedAggregateInvestmentIncomeOverThreshold,

            @FormLine(
                    form = Form.T2,
                    line = "G",
                    name = "Passive income business limit reduction",
                    precision = Precision.DOLLARS)
            Money passiveIncomeReduction,

            @FormLine(
                    form = Form.T2,
                    line = "422",
                    name = "The greater of amount E and amount G",
                    precision = Precision.DOLLARS)
            Money reduction,

            @FormLine(form = Form.T2, line = "426", name = "Reduced business limit", precision = Precision.DOLLARS)
            Money reducedBusinessLimit,

            @FormLine(form = Form.T2, line = "515", name = "Business limit assigned", precision = Precision.DOLLARS)
            Money businessLimitAssigned,

            @FormLine(
                    form = Form.T2,
                    line = "428",
                    name = "Reduced business limit after assignment",
                    precision = Precision.DOLLARS)
            Money businessLimitAfterAssignment,

            @Nullable Schedule23 schedule23)
            implements Deflatable<Lines> {

        public Lines {
            requireNonNull(businessLimit);
            requireNonNull(largeCorporationAmount);
            requireNonNull(taxableCapitalReduction);
            requireNonNull(adjustedAggregateInvestmentIncome);
            requireNonNull(adjustedAggregateInvestmentIncomeOverThreshold);
            requireNonNull(passiveIncomeReduction);
            requireNonNull(reduction);
            requireNonNull(reducedBusinessLimit);
            requireNonNull(businessLimitAssigned);
            requireNonNull(businessLimitAfterAssignment);
        }

        @Override
        public Lines deflate(Factor f) {
            return toBuilder()
                    .businessLimit(businessLimit.deflate(f))
                    .largeCorporationAmount(largeCorporationAmount.deflate(f))
                    .taxableCapitalReduction(taxableCapitalReduction.deflate(f))
                    .adjustedAggregateInvestmentIncome(adjustedAggregateInvestmentIncome.deflate(f))
                    .adjustedAggregateInvestmentIncomeOverThreshold(
                            adjustedAggregateInvestmentIncomeOverThreshold.deflate(f))
                    .passiveIncomeReduction(passiveIncomeReduction.deflate(f))
                    .reduction(reduction.deflate(f))
                    .reducedBusinessLimit(reducedBusinessLimit.deflate(f))
                    .businessLimitAssigned(businessLimitAssigned.deflate(f))
                    .businessLimitAfterAssignment(businessLimitAfterAssignment.deflate(f))
                    .schedule23(Deflatable.deflateNullable(schedule23, f))
                    .build();
        }
    }

    /** Schedule 23's columns for the corporation. */
    @Builder(toBuilder = true)
    public record Schedule23(
            @FormLine(
                    form = Form.T2_SCHEDULE_23,
                    line = "4",
                    name = "Business limit for the year before the allocation",
                    precision = Precision.DOLLARS)
            Money limitBeforeAllocation,

            @FormLine(form = Form.T2_SCHEDULE_23, line = "5", name = "Percentage of the business limit")
            Rate percentage,

            @FormLine(
                    form = Form.T2_SCHEDULE_23,
                    line = "6",
                    name = "Business limit allocated",
                    precision = Precision.DOLLARS)
            Money allocated)
            implements Deflatable<Schedule23> {

        public Schedule23 {
            requireNonNull(limitBeforeAllocation);
            requireNonNull(percentage);
            requireNonNull(allocated);
        }

        @Override
        public Schedule23 deflate(Factor f) {
            return toBuilder()
                    .limitBeforeAllocation(limitBeforeAllocation.deflate(f))
                    .allocated(allocated.deflate(f))
                    .build();
        }
    }

    /**
     * A member's limit for a whole year and its days: line 410 by them (s. 125(5)(b)), the grinds (line 422) worked
     * from it as written.
     *
     * @param year    line 410 before the days: its limit under s. 125(2) or (3), for a later taxation year ending in
     *                the calendar year the lesser of that and its first one's (s. 125(5)(a))
     * @param days    its days in a year of less than 51 weeks, else 365
     * @param columns Schedule 23's, for a member of a group of more than one
     */
    @Builder(toBuilder = true)
    private record Allocation(
            long days, Money year, @Nullable Schedule23 columns) {

        Allocation {
            requireNonNull(year);
        }

        /** Line 410, or the province's limit as it reads line 410: by its days, in dollars. */
        Money written() {
            return byDays(year).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        }

        /**
         * s. 125(5.1)'s A, unrounded: {@code year} (for a later taxation year ending in the calendar year the lesser of
         * (5)(a)(i) and (ii), each the limit s. 125(3) determines, before (3.1) reduces it) less what it assigns (s.
         * 125(3.1): the business limit under (2), (3) or (4), which (5)(a) gives "notwithstanding" them, is reduced),
         * then by its days (s. 125(5)(b): "determined without reference to this paragraph"). Nil at least: s. 125(5.1)
         * gives "the amount, if any, by which" it exceeds the grind.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "125(3.1)", name = "Reduction — business limit")
        WorkingMoney lessAssigned(Money assigned) {
            return byDays(year.minus(assigned).atLeastZero());
        }

        /**
         * {@link #lessAssigned} as E and G read it ({@link CorporateTaxTables.Limit}): the limit less what it assigns,
         * its days in the one pro rata with the grind's fraction.
         */
        CorporateTaxTables.Limit grinding(Money assigned) {
            Money limit = year.minus(assigned).atLeastZero();
            return fraction -> limit.toWorking().times(fraction.times(days).dividedBy(DAYS_IN_YEAR));
        }

        private WorkingMoney byDays(Money limit) {
            return days == DAYS_IN_YEAR
                    ? limit.toWorking()
                    : limit.proRata(BigDecimal.valueOf(days), BigDecimal.valueOf(DAYS_IN_YEAR));
        }
    }

    static Map<CorporationId, Assigned> assign(
            Year year,
            CorporateTaxTables tables,
            Map<AssociatedGroup.Key, AssociatedMembers> groups,
            ByProvince<ProvincialCorporateTax> provinces) {
        Function<CorporateTaxYear, WorkingMoney> businessIncome =
                c -> T2Schedule1.businessIncome(year, c, tables.federal())
                        .plus(T2Schedule7.eligibleDeemedActiveBusinessIncome(c));
        var assigned = new LinkedHashMap<CorporationId, Assigned>();
        groups.values().forEach(group -> {
            Money aaii = group.adjustedAggregateInvestmentIncome();
            Money capital = group.taxableCapital();
            var federal = allocate(
                    year, tables.federal().getBusinessLimit(), group, CorporateTaxYear::findFirstYearBusinessLimit);
            var lines = new HashMap<CorporationId, Lines>();
            group.members()
                    .forEach(c ->
                            lines.put(c.getId(), lines(tables, c, getRequired(federal, c.getId()), aaii, capital)));
            var provincialShares = new HashMap<CorporationId, ProvincialCorporateTax.BusinessLimit>();
            group.members().stream()
                    .map(CorporateTaxYear::getProvince)
                    .distinct()
                    .forEach(province -> {
                        var tax = provinces.get(province);
                        var shares = allocate(
                                year,
                                tax.businessLimit(year),
                                group,
                                c -> c.findFirstYearBusinessLimit()
                                        .map(first -> tax.firstYearBusinessLimit(year, tables, first)));
                        group.members().stream()
                                .filter(c -> c.getProvince() == province)
                                .forEach(c -> provincialShares.put(
                                        c.getId(),
                                        tax.businessLimit(
                                                year,
                                                tables,
                                                getRequired(shares, c.getId()).written(),
                                                getRequired(lines, c.getId()))));
                    });
            for (var c : group.members()) {
                var its = getRequired(lines, c.getId());
                var share = getRequired(provincialShares, c.getId());
                assigned.put(
                        c.getId(),
                        Assigned.builder()
                                .federal(its.businessLimitAfterAssignment())
                                .provincial(provincial(c, share.limit(), group.key(), businessIncome))
                                .provincialShare(share)
                                .lines(its)
                                .build());
            }
        });
        return assigned;
    }

    /**
     * Each member's limit: alone, the whole; in a group, by its percentage in the agreement (Schedule 23 column 5),
     * column 6 in dollars: nil for one giving none (s. 125(2): no agreement filed), and for all when they and the
     * outside associates' add to more than 100% (s. 125(3)(b)). A later taxation year ending in the calendar year has
     * the lesser of that and what its first one ending in it was allocated of this limit ({@code firstYear}; s.
     * 125(5)(a), which reads the limit under s. 125(3) or (4) for each year, so before the days and the reductions):
     * line 410's, of which (3.1) takes this year's assignment ({@link Allocation#lessAssigned}). Each by its days.
     */
    private static Map<CorporationId, Allocation> allocate(
            Year year, Money limit, AssociatedMembers group, Function<CorporateTaxYear, Optional<Money>> firstYear) {
        var allocations = new HashMap<CorporationId, Allocation>();
        var members = group.members();
        if (!group.key().associated()) {
            var c = members.getFirst();
            allocations.put(
                    c.getId(),
                    Allocation.builder().year(limit).days(days(c, year)).build());
            return allocations;
        }
        for (var c : members) {
            Rate share = AssociatedMembers.share(c);
            Rate allocated = group.overAllocated() ? Rate.ZERO : share;
            Money column6 = limit.times(allocated).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
            allocations.put(
                    c.getId(),
                    Allocation.builder()
                            .year(firstYear.apply(c).map(column6::min).orElse(column6))
                            .days(days(c, year))
                            .columns(columns(limit, share, column6))
                            .build());
        }
        return allocations;
    }

    /**
     * The least percentage of the limit each member assigning part of it needs for its assignments (s. 125(3.2): what
     * it assigns is of its limit under s. 125(3)), at column 5's precision, rounded up; none for one assigning nothing.
     */
    static Map<CorporationId, Rate> floors(CorporateTaxTables tables, AssociatedMembers group) {
        var floors = new LinkedHashMap<CorporationId, Rate>();
        for (var c : group.members()) {
            Money assigned = c.businessLimitAssigned();
            if (assigned.isPositive()) {
                floors.put(
                        c.getId(),
                        assigned.toWorking()
                                .shareOf(tables.federal().getBusinessLimit(), COLUMN_5_SCALE, RoundingMode.CEILING));
            }
        }
        return floors;
    }

    /**
     * The agreement's percentages with each member assigning part of its limit given at least what its assignments
     * need ({@link #floors}), what that adds taken back from the others past their own floors, the smallest business
     * income first ({@code largestFirst} read from its end). The floors together never pass what's left: a request
     * where they would is refused (AssignmentsWithinTheirConditions).
     */
    private static Map<CorporationId, Rate> floored(
            Map<CorporationId, Rate> shares,
            Map<CorporationId, Rate> floors,
            List<CorporateTaxYear> largestFirst,
            Rate left) {
        if (floors.isEmpty()) {
            return shares;
        }
        var floored = new LinkedHashMap<>(shares);
        floors.forEach((id, floor) -> {
            if (floored.getOrDefault(id, Rate.ZERO).compareTo(floor) < 0) {
                floored.put(id, floor);
            }
        });
        Rate over = floored.values().stream().reduce(Rate.ZERO, Rate::plus).minus(left);
        for (var c : largestFirst.reversed()) {
            if (!over.isPositive()) {
                break;
            }
            Rate room = floored.getOrDefault(c.getId(), Rate.ZERO).minus(floors.getOrDefault(c.getId(), Rate.ZERO));
            Rate take = room.min(over);
            if (take.isPositive()) {
                floored.put(c.getId(), getRequired(floored, c.getId()).minus(take));
                over = over.minus(take);
            }
        }
        return floored;
    }

    /**
     * {@code LARGEST_INCOME_FIRST}'s agreement for an associated group none of whose members gives a percentage: what
     * the agreement leaves the request's members of the group's limit after the grinds, to the largest business income
     * first, each no more than its own, as percentages of the whole limit at Schedule 23 column 5's precision (two
     * decimals of a percent, its fillable form's), never past what's left: where the limit runs out on a member, it
     * takes the rest and those its own income caps before it are rounded down; where it runs out on none, those are
     * rounded up, so each still covers its income, and the largest takes the rest. What's left is 100% less the outside
     * associates' given percentages (s. 125(3)(a): the total assigned "does not exceed 100%"), none where they add to
     * 100% or more; the whole where there are none. Outside associates whose percentage isn't given, or a named group
     * of one without them, file nil for every member: the request can't say what the others agreed (s. 125(2)). A
     * member in a later taxation year ending in the calendar year counts its income, and is given, no more than the
     * percentage its first one was allocated (s. 125(5)(a): past it the agreement gives it nothing); what no member can
     * take is left unassigned.
     */
    static Map<CorporationId, Rate> largestIncomeFirst(Year year, CorporateTaxTables tables, AssociatedMembers group) {
        var members = group.members();
        var shares = new LinkedHashMap<CorporationId, Rate>();
        var leftToMembers = left(group);
        if (leftToMembers.isEmpty()) {
            members.forEach(c -> shares.put(c.getId(), Rate.ZERO));
            return shares;
        }
        Rate left = leftToMembers.get();
        WorkingMoney ground =
                tables.federalBusinessLimit(group.adjustedAggregateInvestmentIncome(), group.taxableCapital());
        // A later taxation year ending in the calendar year has no more than its first one's limit, of which (3.1)
        // takes what it assigns (s. 125(5)(a)): its income counts up to that share of the limit, and it is given no
        // more.
        var most = new HashMap<CorporationId, Rate>();
        members.forEach(c -> firstYearShare(tables, c)
                .ifPresent(share ->
                        most.put(c.getId(), Rate.of(share.value().setScale(COLUMN_5_SCALE, RoundingMode.DOWN)))));
        Function<CorporateTaxYear, WorkingMoney> businessIncome = c -> {
            WorkingMoney income = activeBusinessIncome(year, c, tables.federal());
            Rate cap = most.get(c.getId());
            return cap == null ? income : income.min(ground.times(cap));
        };
        var largestFirst =
                members.stream().sorted(comparing(businessIncome).reversed()).toList();
        // Where the limit runs out on a member, it takes the rest, and those its own income caps before it are rounded
        // down (what they lose it can use); where it runs out on none, they're rounded up (the limit left over covers
        // it) and the largest takes the rest. Those after the one it runs out on, nil.
        WorkingMoney incomes = WorkingMoney.ZERO;
        for (var c : members) {
            incomes = incomes.plus(businessIncome.apply(c).atLeastZero());
        }
        WorkingMoney available = ground.times(left);
        RoundingMode capped = incomes.isGreaterThan(available) ? RoundingMode.DOWN : RoundingMode.CEILING;
        WorkingMoney remaining = available;
        CorporationId rest = largestFirst.getFirst().getId();
        Rate total = Rate.ZERO;
        boolean ranOut = !available.isPositive();
        for (var c : largestFirst) {
            WorkingMoney income = businessIncome.apply(c).atLeastZero();
            Rate share = Rate.ZERO;
            if (!ranOut) {
                if (income.isGreaterThan(remaining)) {
                    ranOut = true;
                    rest = c.getId();
                } else {
                    share = income.shareOf(ground, COLUMN_5_SCALE, capped).min(left.minus(total));
                    Rate cap = most.get(c.getId());
                    if (cap != null) {
                        share = share.min(cap);
                    }
                    remaining = remaining.minus(income);
                }
            }
            shares.put(c.getId(), share);
            total = total.plus(share);
        }
        if (most.isEmpty()) {
            shares.merge(rest, left.minus(total), Rate::plus);
            return floored(shares, floors(tables, group), largestFirst, left);
        }
        // The rest to the member it ran out on (or the largest), then to the others largest first, each up to what a
        // later year can use; what none can is assigned to no one (s. 125(3)(a): the total "does not exceed 100%").
        Rate unassigned = left.minus(total);
        var takers = new ArrayList<CorporationId>();
        takers.add(rest);
        largestFirst.forEach(c -> takers.add(c.getId()));
        for (var id : takers) {
            Rate cap = most.get(id);
            Rate room = cap == null ? unassigned : unassigned.min(cap.minus(getRequired(shares, id)));
            if (room.isPositive()) {
                shares.merge(id, room, Rate::plus);
                unassigned = unassigned.minus(room);
            }
        }
        return floored(shares, floors(tables, group), largestFirst, left);
    }

    /**
     * What the group's agreement can leave the request's members (s. 125(3)(a): the total assigned "does not exceed
     * 100%"): 100% less the outside associates' given percentages, none where they add to 100% or more, the whole where
     * there are none; not known where their percentage isn't given, or for a named group of one without them (the
     * request can't say what the others agreed).
     */
    static Optional<Rate> left(AssociatedMembers group) {
        var outside = group.findOutside();
        var outsideShare = outside.isPresent()
                ? outside.get().findBusinessLimitShare()
                : group.members().size() == 1 ? Optional.<Rate>empty() : Optional.of(Rate.ZERO);
        return outsideShare.map(share -> share.compareTo(Rate.ONE) >= 0 ? Rate.ZERO : Rate.ONE.minus(share));
    }

    /**
     * A member's limits on 100% of the group's agreement, assigning nothing (s. 125(3)(a), (5)(b), (5.1); the
     * province's as its Act works them), in dollars: a percentage's worth of each is that share of it, the grinds being
     * shares of line 410, up to {@code most}.
     *
     * @param limit      the limit on 100% before the days (s. 125(2), (3)): what an assignment is of
     * @param line410    line 410, by the year's days
     * @param federal    line 428
     * @param provincial the province's limit
     * @param most       the percentage past which the agreement gives either limit no more: what its first taxation
     *                   year ending in the calendar year was allocated, of the whole limit (the province's the same
     *                   percentage of its own, s. 125(5)(a) and the province's tax Act); none for a year that isn't a
     *                   later one
     */
    @Builder(toBuilder = true)
    record PerShare(
            Money limit,
            Money line410,
            Money federal,
            Money provincial,
            @Nullable Rate most) {

        PerShare {
            requireNonNull(limit);
            requireNonNull(line410);
            requireNonNull(federal);
            requireNonNull(provincial);
        }
    }

    static PerShare perShare(
            Year year,
            CorporateTaxTables tables,
            CorporateTaxYear c,
            AssociatedMembers group,
            ProvincialCorporateTax province) {
        var unassigned = c.withBusinessLimitAssignments(Map.of());
        long days = days(c, year);
        var federal = Allocation.builder()
                .year(tables.federal().getBusinessLimit())
                .days(days)
                .build();
        var lines =
                lines(tables, unassigned, federal, group.adjustedAggregateInvestmentIncome(), group.taxableCapital());
        var provincial = Allocation.builder()
                .year(province.businessLimit(year))
                .days(days)
                .build();
        return PerShare.builder()
                .limit(tables.federal().getBusinessLimit())
                .line410(lines.businessLimit())
                .federal(lines.businessLimitAfterAssignment())
                .provincial(province.businessLimit(year, tables, provincial.written(), lines)
                        .limit())
                .most(firstYearShare(tables, c).orElse(null))
                .build();
    }

    /**
     * What a member's first taxation year ending in the calendar year was allocated, as a share of the whole limit: the
     * percentage past which a later year's agreement gives it no more (s. 125(5)(a)); none for a year that isn't one.
     */
    private static Optional<Rate> firstYearShare(CorporateTaxTables tables, CorporateTaxYear c) {
        return c.findFirstYearBusinessLimit()
                .map(first -> first.toWorking().shareOf(tables.federal().getBusinessLimit()));
    }

    /**
     * The province's limit for a member (its {@code share}, after what it assigns): alone, then no more than its
     * business income (the province's tax reads no more of it); the cap comes after the assignment, which comes off the
     * limit, not off the income (its small business income is the least of the two).
     */
    private static Money provincial(
            CorporateTaxYear c,
            Money share,
            AssociatedGroup.Key key,
            Function<CorporateTaxYear, WorkingMoney> businessIncome) {
        return key.associated()
                ? share
                : share.min(businessIncome.apply(c).atLeastZero().toMoney(Precision.DOLLARS, RoundingMode.HALF_UP));
    }

    /**
     * Each line written in whole dollars, half up (lines 410, 415, 417, 422, 426, 428; Schedule 23's column 6), the
     * later lines from the written ones.
     *
     * The Act takes the assignment off before the days and the grinds, where T2 page 4 takes it after both: s. 125(3.1)
     * reduces the business limit "under subsection (2), (3) or (4)" by what s. 125(3.2) assigns of it, s. 125(5)(b)
     * prorates that, and s. 125(5.1)'s A is "the amount that would, but for this subsection, be the corporation's
     * business limit" (CRA's Budget 2018 Q&A on the rules: the limit "is reduced by any portion that the CCPC assigns
     * to another corporation. The CCPC's remaining business limit is then further reduced"). So line 410 is the form's
     * (the limit by the days), A a working figure, E and G (line 422's) on it, line 426 line 410 less line 422, and
     * line 428 A less line 422: the Act's limit on the form's lines (docs/model/corporate-tax.md, Readings).
     */
    private static Lines lines(
            CorporateTaxTables tables, CorporateTaxYear c, Allocation allocation, Money aaii, Money capital) {
        var grind = tables.federal().getBusinessLimitGrinds().getTaxableCapital();
        Money limit = allocation.written();
        Money largeCorporationAmount = capital.minus(grind.getFrom())
                .atLeastZero()
                .times(grind.getLargeCorporationRate())
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money investmentIncome = aaii.roundedToDollar();
        Money assigned = c.businessLimitAssigned();
        WorkingMoney limitLessAssigned = allocation.lessAssigned(assigned);
        // T2 page 4: E is that × line 415 / 90,000 (line 415 at the cap's capital, $50 million, s. 125(5.1)(a)), F line
        // 417 less $50,000, G it / $100,000 × F (s. 125(5.1)(b)), each written in dollars.
        var grinding = allocation.grinding(assigned);
        Money taxableCapitalReduction = tables.taxableCapitalReduction(grinding, largeCorporationAmount);
        Money overThreshold = tables.passiveIncomeOverThreshold(investmentIncome);
        Money passiveIncomeReduction =
                tables.passiveIncomeReduction(grinding, overThreshold).toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        Money reduction = taxableCapitalReduction.max(passiveIncomeReduction);
        Money reduced = limit.minus(reduction).atLeastZero();
        // Line 428: the Act's limit, A less line 422 (s. 125(5.1)), not line 426 less line 515 (their order on the form
        // takes the assignment off after the days, s. 125(5)(b), and the grinds).
        Money afterAssignment = limitLessAssigned
                .minus(reduction.toWorking())
                .atLeastZero()
                .toMoney(Precision.DOLLARS, RoundingMode.HALF_UP);
        return Lines.builder()
                .businessLimit(limit)
                .largeCorporationAmount(largeCorporationAmount)
                .taxableCapitalReduction(taxableCapitalReduction)
                .adjustedAggregateInvestmentIncome(investmentIncome)
                .adjustedAggregateInvestmentIncomeOverThreshold(overThreshold)
                .passiveIncomeReduction(passiveIncomeReduction)
                .reduction(reduction)
                .reducedBusinessLimit(reduced)
                .businessLimitAssigned(assigned)
                .businessLimitAfterAssignment(afterAssignment)
                .schedule23(allocation.columns())
                .build();
    }

    private static Schedule23 columns(Money limit, Rate share, Money allocated) {
        return Schedule23.builder()
                .limitBeforeAllocation(limit)
                .percentage(share)
                .allocated(allocated)
                .build();
    }

    /**
     * Non-PSB operating business income plus SBD-eligible s. 129(6) deemed active business income for Schedule 23 group
     * sharing ({@link #largestIncomeFirst}). Unassociated {@link #provincial} reads {@link T2Schedule1} plus
     * {@code s. 129(6)} directly so standalone PSB {@code businessLimit} is preserved while
     * {@link ProvincialCorporateTax} still caps small business income at {@link T2Schedule7#activeBusinessIncome()}.
     */
    static WorkingMoney activeBusinessIncome(Year year, CorporateTaxYear c, CorporateTaxTables.Federal fed) {
        WorkingMoney own =
                c.carriesOnPersonalServicesBusiness() ? WorkingMoney.ZERO : T2Schedule1.businessIncome(year, c, fed);
        return own.plus(T2Schedule7.eligibleDeemedActiveBusinessIncome(c));
    }

    /** s. 125(5)(b): a year of less than 51 weeks has the limit by its days over 365. */
    private static long days(CorporateTaxYear c, Year year) {
        var taxYear = c.taxYear(year);
        return taxYear.isShort() ? taxYear.days() : DAYS_IN_YEAR;
    }
}
