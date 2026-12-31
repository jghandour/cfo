package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * An associated group's totals for the year (or a corporation's alone), once each member's return is done: what its
 * payments and next year's business limit are tested against. The corporations outside the request count with their
 * figures where given; one not given isn't shown.
 *
 * @param priorTaxableIncome last year's, as each member's opening gives it, nil for a member of a group with no year
 *                           ended in the last calendar year ((C)(II)), with the outside associates'; nil where theirs
 *                           isn't given (priorShown then false)
 * @param priorBusinessLimit the total of each member's own for last year, as its opening gives it (nil likewise), with
 *                           the outside associates'
 * @param priorShown         every member's opening gives last year's taxable income and business limit, or, in a group,
 *                           says it had no year ended in the last calendar year, and the outside associates' are given:
 *                           the facts s. 248(1) "balance-due day" (d)(i)(C) asks
 * @param smallCcpc          s. 157(1.2)(a), (b): the taxable income, this year or last, and the taxable capital, this
 *                           year or last, each within its limit, the associates' added ((1.3)(b), (1.4)(b)); with no
 *                           preceding taxation year, this year's alone
 */
@Builder(toBuilder = true)
record AssociatedGroup(Money priorTaxableIncome, Money priorBusinessLimit, boolean priorShown, boolean smallCcpc) {

    AssociatedGroup {
        requireNonNull(priorTaxableIncome);
        requireNonNull(priorBusinessLimit);
    }

    /**
     * Whether last year's taxable income was within last year's business limit (s. 248(1) "balance-due day" (d)(i)(C):
     * alone, its own, (I); associated this year, the totals of the members' own, (II)); not shown without last year's
     * figures.
     */
    boolean withinLastYearsLimit() {
        return priorShown && priorTaxableIncome.compareTo(priorBusinessLimit) <= 0;
    }

    /**
     * Next year's year before last, this year's opening's: what next year's last year's balance-due day reads (s. 248(1)
     * "balance-due day" (d)(i), this year the "current year"): last year's claim ((A)) and last year's taxable income
     * and business limit as (C) tests them, its own alone, this year's group's totals associated ((II)); none where they
     * aren't shown.
     */
    Optional<Opening.YearBeforeLast> nextYearBeforeLast(Opening opening) {
        return priorShown
                ? Optional.of(Opening.YearBeforeLast.builder()
                        .taxableIncome(priorTaxableIncome)
                        .businessLimit(priorBusinessLimit)
                        .smallBusinessDeductionClaimed(opening.isSmallBusinessDeductionClaimed())
                        .build())
                : Optional.empty();
    }

    sealed interface Key permits Named, Alone {
        /**
         * Associated with another corporation in the year (s. 125(2)): a named group, the request's other members or
         * ones it doesn't hold.
         */
        boolean associated();
    }

    @Builder(toBuilder = true)
    record Named(String name) implements Key {
        Named {
            requireNonNull(name);
        }

        @Override
        public boolean associated() {
            return true;
        }
    }

    @Builder(toBuilder = true)
    record Alone(CorporationId corporationId) implements Key {
        Alone {
            requireNonNull(corporationId);
        }

        @Override
        public boolean associated() {
            return false;
        }
    }

    static Key key(CorporateTaxYear c) {
        var name = c.getAssociatedGroup();
        return name != null
                ? Named.builder().name(name).build()
                : Alone.builder().corporationId(c.getId()).build();
    }

    /** Next year's group (s. 256(1)): as the request's nextYear names it, else this year's; none for one closing. */
    static Optional<Key> nextKey(CorporateTaxYear c) {
        var next = c.findNextYear();
        if (next.isEmpty()) {
            return Optional.of(key(c));
        }
        if (next.get().isCloses()) {
            return Optional.empty();
        }
        var name = next.get().getAssociatedGroup();
        return Optional.of(
                name != null
                        ? Named.builder().name(name).build()
                        : Alone.builder().corporationId(c.getId()).build());
    }

    /**
     * Next year's business limit for each corporation (s. 125(5.1): its next year's group's adjusted aggregate
     * investment income and taxable capital for this year, the outside associates' with this year's group's own); nil
     * for one closing. Next year is taken to end in the next calendar year, so a member whose last year ended in this
     * one adds that year's adjusted aggregate investment income and those before it that ended in it ((b) E: "each
     * taxation year ... that ended in the preceding calendar year").
     */
    static Map<CorporationId, Money> nextBusinessLimits(
            Year year,
            CorporateTaxTables tables,
            List<CorporateTaxYear> corporations,
            Map<CorporationId, CorporateTax> taxes) {
        var groups = new LinkedHashMap<Key, List<CorporateTaxYear>>();
        corporations.forEach(c -> nextKey(c)
                .ifPresent(
                        k -> groups.computeIfAbsent(k, _ -> new ArrayList<>()).add(c)));
        var byGroup = new LinkedHashMap<Key, Money>();
        groups.forEach((k, members) -> {
            var stayed = members.stream().filter(c -> key(c).equals(k)).toList();
            byGroup.put(
                    k,
                    tables.federalBusinessLimit(
                                    sum(
                                                    members,
                                                    c -> getRequired(taxes, c.getId())
                                                            .adjustedAggregateInvestmentIncome()
                                                            .plus(earlierYearsEndedIn(year, c)))
                                            .plus(AssociatedMembers.outsideFigure(
                                                    stayed, OutsideAssociates::getAdjustedAggregateInvestmentIncome)),
                                    sum(members, T2Schedule33::taxableCapital)
                                            .plus(AssociatedMembers.outsideFigure(
                                                    stayed, OutsideAssociates::getTaxableCapital)))
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
        });
        var limits = new LinkedHashMap<CorporationId, Money>();
        corporations.forEach(c -> limits.put(
                c.getId(), nextKey(c).map(k -> getRequired(byGroup, k)).orElse(Money.ZERO)));
        return limits;
    }

    /**
     * The adjusted aggregate investment income of a member's taxation years before this one that ended in
     * {@code year}, the calendar year this one ends in: the last year's and those before it, where the last ended in
     * it; else none.
     */
    static Money earlierYearsEndedIn(Year year, CorporateTaxYear c) {
        return c.lastYearEndedIn(year)
                ? c.getOpening().adjustedAggregateInvestmentIncomeOfItsCalendarYear()
                : Money.ZERO;
    }

    /**
     * Each corporation's group totals, as its balance-due day reads them: the same for every member but a subsidiary
     * wound up into another member, whose own reading leaves s. 88(1)(e.9) out ("to any corporation (other than the
     * subsidiary)").
     */
    static Map<CorporationId, AssociatedGroup> of(
            Year year,
            CorporateTaxTables tables,
            Map<Key, AssociatedMembers> groups,
            Map<CorporationId, CorporateTax> taxes) {
        var totals = new LinkedHashMap<CorporationId, AssociatedGroup>();
        groups.forEach((key, group) -> {
            var received = firstReceipts(group);
            var common = totals(year, tables, group, taxes, received, null);
            group.members().forEach(c -> {
                var own = received.containsKey(c.getId())
                        ? totals(year, tables, group, taxes, received, c.getId())
                        : common;
                totals.put(c.getId(), smallCcpcAsLastYearWas(tables, group, c, taxes, own));
            });
        });
        return totals;
    }

    /**
     * The members wound up into another member, each with the day that member first received an asset of it on the
     * winding-up: associated with each other this year, s. 88(1)(e.9)(iii) reaches them.
     */
    private static Map<CorporationId, LocalDate> firstReceipts(AssociatedMembers group) {
        var received = new HashMap<CorporationId, LocalDate>();
        if (!group.key().associated()) {
            return received;
        }
        var ids = group.members().stream().map(CorporateTaxYear::getId).collect(Collectors.toSet());
        group.members()
                .forEach(c -> c.getOpening()
                        .getWoundUpSubsidiaries()
                        .forEach(s -> s.findCorporationId()
                                .filter(ids::contains)
                                .ifPresent(id -> received.put(
                                        id, s.findFirstAssetReceivedDate().orElseThrow()))));
        return received;
    }

    private static AssociatedGroup totals(
            Year year,
            CorporateTaxTables tables,
            AssociatedMembers group,
            Map<CorporationId, CorporateTax> taxes,
            Map<CorporationId, LocalDate> received,
            @Nullable CorporationId subsidiaryReading) {
        Function<CorporateTaxYear, CorporateTax> tax = c -> getRequired(taxes, c.getId());
        var members = group.members();
        var taxableIncome = withOutside(
                sum(members, c -> tax.apply(c).taxableIncome()), group, OutsideAssociates::findTaxableIncomeThisYear);
        boolean associated = group.key().associated();
        var lastYearsTaxableIncome = lastYearsTaxableIncome(members)
                .flatMap(m -> withOutside(m, group, OutsideAssociates::findTaxableIncomeLastYear));
        Predicate<CorporateTaxYear> nil = c -> deemedNil(year, c, received, subsidiaryReading);
        var priorTaxableIncome = withOutside(
                sum(
                        members,
                        c -> lastCalendarYears(
                                year, c, associated, nil.test(c), subsidiaryReading, PriorFigure.TAXABLE_INCOME)),
                group,
                OutsideAssociates::findTaxableIncomeLastYear);
        var priorBusinessLimit = withOutside(
                sum(
                        members,
                        c -> lastCalendarYears(
                                year, c, associated, nil.test(c), subsidiaryReading, PriorFigure.BUSINESS_LIMIT)),
                group,
                OutsideAssociates::findBusinessLimitLastYear);
        var capital = withOutside(
                sum(members, T2Schedule33::taxableCapital), group, OutsideAssociates::findTaxableCapitalThisYear);
        return AssociatedGroup.builder()
                .priorTaxableIncome(priorTaxableIncome.orElse(Money.ZERO))
                .priorBusinessLimit(priorBusinessLimit.orElse(Money.ZERO))
                .priorShown(priorTaxableIncome.isPresent()
                        && priorBusinessLimit.isPresent()
                        && openingsGiveLastYear(year, members, associated, nil))
                .smallCcpc(smallCcpc(
                        tables,
                        Stream.of(taxableIncome, lastYearsTaxableIncome),
                        Stream.of(capital, Optional.of(group.lastYearsTaxableCapital()))))
                .build();
    }

    /**
     * s. 157(1.2)(a), (b): the taxable income (s. 157(1.3)) and the taxable capital (s. 157(1.4)), each this year's or
     * last's (a figure not known not within it), within its limit.
     */
    private static boolean smallCcpc(
            CorporateTaxTables tables, Stream<Optional<Money>> taxableIncomes, Stream<Optional<Money>> capitals) {
        var quarterly = tables.payments().getInstalments().getQuarterly();
        return anyWithin(taxableIncomes, quarterly.getTaxableIncomeLimit())
                && anyWithin(capitals, quarterly.getTaxableCapitalLimit());
    }

    /**
     * s. 157(1.2)(a), (b) as the member's preceding taxation year was. With none (no opening), the preceding year's
     * alternatives aren't there, so this year's figures alone. Associated this year but not last (its opening's
     * {@code associated}): s. 157(1.3) and (1.4) read for the preceding taxation year ask whether it was associated "in
     * the particular taxation year", that year, so for last year its own taxable income and taxable capital alone
     * ((a)), this year's with its associates' ((b)). Else the group's.
     */
    private static AssociatedGroup smallCcpcAsLastYearWas(
            CorporateTaxTables tables,
            AssociatedMembers group,
            CorporateTaxYear c,
            Map<CorporationId, CorporateTax> taxes,
            AssociatedGroup common) {
        if (!c.hasPrecedingYear()) {
            return withLastYear(tables, group, taxes, common, null, null);
        }
        if (group.key().associated() && !c.getOpening().isAssociated()) {
            return withLastYear(
                    tables,
                    group,
                    taxes,
                    common,
                    c.getOpening().findTaxableIncome().orElse(null),
                    T2Schedule33.lastYear(c.getOpening()));
        }
        return common;
    }

    /** This year's group's figures with the preceding year's as given (none: not there). */
    private static AssociatedGroup withLastYear(
            CorporateTaxTables tables,
            AssociatedMembers group,
            Map<CorporationId, CorporateTax> taxes,
            AssociatedGroup common,
            @Nullable Money lastYearsTaxableIncome,
            @Nullable Money lastYearsTaxableCapital) {
        var members = group.members();
        var taxableIncome = withOutside(
                sum(members, m -> getRequired(taxes, m.getId()).taxableIncome()),
                group,
                OutsideAssociates::findTaxableIncomeThisYear);
        var capital = withOutside(
                sum(members, T2Schedule33::taxableCapital), group, OutsideAssociates::findTaxableCapitalThisYear);
        return common.toBuilder()
                .smallCcpc(smallCcpc(
                        tables,
                        Stream.of(taxableIncome, Optional.ofNullable(lastYearsTaxableIncome)),
                        Stream.of(capital, Optional.ofNullable(lastYearsTaxableCapital))))
                .build();
    }

    /**
     * The members' taxable income for the preceding taxation year (s. 157(1.3)), each opening's (T2 line 360); a member
     * with no preceding year had no taxation year ending in it, so adds nil. None where an opening doesn't give it.
     */
    private static Optional<Money> lastYearsTaxableIncome(List<CorporateTaxYear> members) {
        var total = Money.ZERO;
        for (var c : members) {
            if (c.hasPrecedingYear()) {
                var own = c.getOpening().findTaxableIncome();
                if (own.isEmpty()) {
                    return Optional.empty();
                }
                total = total.plus(own.get());
            }
        }
        return Optional.of(total);
    }

    /**
     * s. 88(1)(e.9)(iii): a member wound up into another, read by any member but itself, has its taxable income and
     * business limit for a year ending after its parent first received an asset of it deemed nil. Its last year ends the
     * day before this one starts; a receipt is taken at the end of its day, so a year ending that day doesn't end after
     * it.
     */
    private static boolean deemedNil(
            Year year,
            CorporateTaxYear c,
            Map<CorporationId, LocalDate> received,
            @Nullable CorporationId subsidiaryReading) {
        var day = received.get(c.getId());
        return day != null
                && !c.getId().equals(subsidiaryReading)
                && c.taxYear(year).start().minusDays(1).isAfter(day);
    }

    /** The members' with the outside associates' figure; none where there are some and it isn't given. */
    private static Optional<Money> withOutside(
            Money members, AssociatedMembers group, Function<OutsideAssociates, Optional<Money>> figure) {
        return group.findOutside()
                .map(outside -> figure.apply(outside).map(members::plus))
                .orElse(Optional.of(members));
    }

    private enum PriorFigure {
        TAXABLE_INCOME,
        BUSINESS_LIMIT;

        Optional<Money> ofOpening(Opening opening) {
            return switch (this) {
                case TAXABLE_INCOME -> opening.findTaxableIncome();
                case BUSINESS_LIMIT -> opening.findBusinessLimit();
            };
        }

        Optional<Money> ofTheYearBefore(Opening.PrecedingCalendarYear prior) {
            return switch (this) {
                case TAXABLE_INCOME -> prior.findTaxableIncome();
                case BUSINESS_LIMIT -> prior.findBusinessLimit();
            };
        }

        Money ofSubsidiary(Opening.WoundUpSubsidiary subsidiary) {
            return switch (this) {
                case TAXABLE_INCOME -> subsidiary.getTaxableIncome();
                case BUSINESS_LIMIT -> subsidiary.getBusinessLimit();
            };
        }
    }

    /**
     * A member's figure for its last taxation year that ended in the last calendar year, as (C) tests it: nil for one
     * with none in a group ((II)) or deemed nil (s. 88(1)(e.9)(iii)), else its opening's, or, in a group, where its
     * last year ended in this calendar year, its opening's {@code precedingCalendarYear}'s ((II): "their last taxation
     * years that ended in the last calendar year"; alone, (I) reads the preceding taxation year, the opening's); nil
     * where not given (priorShown then false). A parent's has its wound-up subsidiaries' added (s. 88(1)(e.9)(i) associated, (ii)
     * alone: (A) and (B)), but for the subsidiary reading it, to which (e.9) doesn't apply.
     */
    private static Money lastCalendarYears(
            Year year,
            CorporateTaxYear c,
            boolean associated,
            boolean deemedNil,
            @Nullable CorporationId subsidiaryReading,
            PriorFigure figure) {
        var opening = c.getOpening();
        var own = deemedNil || noYearEndedLastCalendarYear(c, associated)
                ? Money.ZERO
                : (associated && c.lastYearEndedIn(year)
                                ? figure.ofTheYearBefore(c.precedingCalendarYear())
                                : figure.ofOpening(opening))
                        .orElse(Money.ZERO);
        return own.plus(opening.getWoundUpSubsidiaries().stream()
                .filter(s -> subsidiaryReading == null
                        || !s.findCorporationId()
                                .filter(subsidiaryReading::equals)
                                .isPresent())
                .map(figure::ofSubsidiary)
                .collect(Money.summing()));
    }

    private static boolean openingsGiveLastYear(
            Year year, List<CorporateTaxYear> members, boolean associated, Predicate<CorporateTaxYear> deemedNil) {
        return members.stream()
                .allMatch(c -> deemedNil.test(c)
                        || noYearEndedLastCalendarYear(c, associated)
                        || ((associated && c.lastYearEndedIn(year))
                                ? c.getOpening()
                                        .findPrecedingCalendarYear()
                                        .filter(p -> p.findTaxableIncome().isPresent()
                                                && p.findBusinessLimit().isPresent())
                                        .isPresent()
                                : c.getOpening().findTaxableIncome().isPresent()
                                        && c.getOpening().findBusinessLimit().isPresent()));
    }

    /**
     * s. 248(1) "balance-due day" (d)(i)(C)(II): a member with no year ended in the last calendar year adds nil, its
     * opening saying so or it having no preceding taxation year at all (its first).
     */
    private static boolean noYearEndedLastCalendarYear(CorporateTaxYear c, boolean associated) {
        return associated && (!c.hasPrecedingYear() || c.getOpening().isNoTaxationYearEndedLastCalendarYear());
    }

    /** Any figure known within the limit, a figure not known not within it. */
    private static boolean anyWithin(Stream<Optional<Money>> figures, Money limit) {
        return figures.flatMap(Optional::stream).anyMatch(m -> m.compareTo(limit) <= 0);
    }

    static Money sum(List<CorporateTaxYear> corporations, Function<CorporateTaxYear, Money> field) {
        Money total = Money.ZERO;
        for (int i = 0; i < corporations.size(); i++) {
            total = total.plus(field.apply(corporations.get(i)));
        }
        return total;
    }
}
