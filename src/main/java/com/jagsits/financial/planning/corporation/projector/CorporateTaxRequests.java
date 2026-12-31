package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.planning.flow.TaxCharacter.*;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.corporate.tax.CdaDay;
import com.jagsits.financial.corporate.tax.CorporateInvestmentIncome;
import com.jagsits.financial.corporate.tax.CorporateT5Slip;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.corporate.tax.CorporateTaxRules;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.NextYear;
import com.jagsits.financial.corporate.tax.OutsideAssociates;
import com.jagsits.financial.corporate.tax.ReceivedOnWindingUp;
import com.jagsits.financial.corporate.tax.SafeIncome;
import com.jagsits.financial.corporate.tax.SubsidiaryPropertyDistributed;
import com.jagsits.financial.corporate.tax.T2Schedule6Parts;
import com.jagsits.financial.corporate.tax.TaxableDividendReceived;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A pay-up is shared among the corporate holders; each dividend from another of the plan's corporations comes with what
 * the calculator asks to tell whether it's connected (s. 186(4)).
 */
public final class CorporateTaxRequests {

    private CorporateTaxRequests() {}

    /** Builds a corporate tax request for the given year and rows (used by wind-up associate lookups). */
    public static CorporateTaxRequest of(Year year, Collection<CorporateTaxYear> corporations) {
        return CorporateTaxRequest.builder()
                .year(year)
                .corporations(List.copyOf(corporations))
                .build();
    }

    @RequiredArgsConstructor
    static final class RequestBuilder {
        private final OwnershipGraph graph;
        private final LifeEvents events;
        private final Associations associations;
        private final InterCorporateLoanBook loanBook;
        private final CorporateTaxRules rules;
        private final LawChanges lawChanges;

        CorporateTaxRequest request(
                Year year,
                List<Corporation> corporations,
                Map<CorporationId, OpenCorporateYear> years,
                Counterparties counterparties,
                Map<CorporationId, CapitalDividendAccountDays> cdaDays) {
            var request = CorporateTaxRequest.builder().year(year);
            var windUps = new LinkedHashMap<CorporationId, WindUpYear>();
            corporations.forEach(c -> counterparties.findWindUp(c.getId()).ifPresent(w -> windUps.put(c.getId(), w)));
            var built = new ArrayList<CorporateTaxYear>();
            var byId = new LinkedHashMap<CorporationId, CorporateTaxYear>();
            var groups = counterparties.groupsAcross().orElseGet(() -> groups(year, corporations, associations));
            var outsideGiven = new HashSet<String>();
            for (var c : corporations) {
                var s = getRequired(years, c.getId());
                var received = new ArrayList<TaxableDividendReceived>();
                for (var child : corporations) {
                    // A holder that passed its shares on in the year (Shareholders.windingsUp) and received nothing on
                    // them
                    // has none to report. What a payer winding up pays up is the calculator's to give the holder, on a
                    // row
                    // of the payer's shareholdings that day, the holder's last from it.
                    var payer = child.getId();
                    boolean windingUp = windUps.containsKey(payer);
                    var payerTaxYear = counterparties.taxYear(payer);
                    var holderTaxYear = s.taxYear();
                    var rawFlows = windingUp
                            ? counterparties.paidButPaidUpTo(payer, c.getId())
                            : counterparties.paidTo(payer, c.getId());
                    boolean sameTaxYear = payerTaxYear.equals(holderTaxYear);
                    var flows = sameTaxYear
                            ? rawFlows
                            : rawFlows.stream()
                                    .filter(f -> holderTaxYear.contains(f.date()))
                                    .toList();
                    var dividends = sameTaxYear
                            ? (windingUp
                                    ? counterparties.dividendsDesignatedButPaidUpTo(payer, c.getId())
                                    : counterparties.dividendsDesignatedTo(payer, c.getId()))
                            : OpenCorporateYear.designated(flows.stream()
                                    .filter(CorporateFlow.Dividend.class::isInstance)
                                    .map(CorporateFlow.Dividend.class::cast)
                                    .toList());
                    var paidUpDay =
                            windingUp ? counterparties.paidUpDayTo(payer, c.getId()) : Optional.<LocalDate>empty();
                    if (graph.holdersIn(payer, payerTaxYear).contains(c.getId())
                            && (dividends.total().isPositive()
                                    || paidUpDay.isPresent()
                                    || graph.holdersAtEndOf(payer, payerTaxYear).contains(c.getId()))) {
                        // Where its account gives the holder a part (the calculator's s. 55(2)), a row a day.
                        boolean byDay = counterparties.givesSafeIncomeOnHand(payer)
                                && !windingUp
                                && dividends
                                        .eligible()
                                        .plus(dividends.nonEligible())
                                        .isPositive();
                        if (paidUpDay.isEmpty() || flows.stream().anyMatch(CorporateFlow.Dividend.class::isInstance)) {
                            received.addAll(receivedFrom(payer, flows, payerTaxYear, associations, dividends, byDay));
                        }
                        paidUpDay
                                .flatMap(day -> associations.valuedShareholdingsOn(payer, day))
                                .ifPresent(held -> received.add(row(payer, held, Dividends.NONE)));
                    }
                }
                var across = counterparties.paidAcrossTo(c.getId());
                for (int k = 0; k < across.size(); k++) {
                    received.addAll(receivedAcross(across.get(k), associations));
                }
                received.addAll(fromTrusts(s, associations, counterparties));
                received.addAll(fromTrustInvestments(s));
                var booked = s.run().booked();
                TaxableAmounts taxable = s.taxable();
                var t5Slips = s.run().t5Slips();
                Money slipInterest =
                        t5Slips.stream().map(CorporateT5Slip::getInterest).collect(Money.summing());
                var allDividendsReceived = new ArrayList<>(received);
                allDividendsReceived.addAll(portfolioDividends(s));
                var corporateYear = CorporateTaxYear.builder()
                        .id(c.getId())
                        .name(c.getName())
                        .associatedGroup(groups.names().get(c.getId()))
                        .firstYearBusinessLimit(
                                groups.names().containsKey(c.getId())
                                        ? s.findFirstYearBusinessLimit(
                                                        associations,
                                                        counterparties::hasYearEndingIn,
                                                        rules::federalBusinessLimit)
                                                .orElse(null)
                                        : null)
                        .outsideAssociates(outside(groups, c.getId(), outsideGiven, counterparties))
                        .nextYear(NextYear.builder()
                                // For a valued open year (e.g. Jul 1..Jun 30 valued on Dec 31), s.inputs().taxYear() is
                                // the
                                // full open taxation year ending in y + 1 (not the truncated filedTaxYear() ending Dec
                                // 31),
                                // so groupOf evaluates its association across the full open year including post-death
                                // days.
                                .associatedGroup((s.inputs().valuedOn() != null
                                                ? associations.groupOf(
                                                        c.getId(), s.inputs().taxYear())
                                                : associations.nextYearGroupOf(
                                                        c.getId(), s.inputs().taxYear()))
                                        .orElse(null))
                                .closes(events.findClosing(c.getId())
                                        .filter(closes -> !closes.isAfter(s.taxYearEnd()))
                                        .isPresent())
                                .build())
                        .province(c.getProvince())
                        .taxYearStart(s.taxYearStart())
                        .taxYearEnd(s.taxYearEnd())
                        .activeBusinessIncome(booked.activeBusinessIncome()
                                .minus(loanBook.deductibleFromBusiness(
                                        c.getId(), s.inputs().filedTaxYear())))
                        .unpaidRemuneration(booked.unpaidRemuneration())
                        .earlierYearsRemunerationPaid(booked.earlierYearsRemunerationPaid())
                        .mealsAndEntertainment(booked.business().get(MEALS_AND_ENTERTAINMENT))
                        .longHaulTruckDriverMeals(booked.business().get(LONG_HAUL_TRUCK_DRIVER_MEALS))
                        .donations(booked.donations())
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .interest(taxable.get(INTEREST)
                                        .minus(slipInterest)
                                        .plus(taxable.get(TRUST_INCOME))
                                        .plus(loanBook.lenderInterestIncome(
                                                c.getId(), s.inputs().filedTaxYear())))
                                .foreignNonBusinessIncome(taxable.get(FOREIGN_INCOME))
                                .foreignNonBusinessTaxPaid(taxable.get(FOREIGN_TAX_WITHHELD))
                                .rentalIncome(booked.realEstateRentalIncome())
                                // Gains/losses on shares of payers winding up in this request are added by WindingUp.
                                .capitalGains(s.run()
                                        .capitalGainsOrLossesWithoutT5()
                                        .minus(booked.sharesGainsFrom(windUps.keySet()))
                                        .plus(booked.realEstateCapitalGains()))
                                .giftedSecuritiesCapitalGains(booked.giftedSecuritiesCapitalGains())
                                .schedule6(s.run().schedule6Without(booked.sharesGainsFrom(windUps.keySet())))
                                .expenses(booked.business()
                                        .get(INVESTMENT_EXPENSE)
                                        .plus(loanBook.deductibleFromInvestment(
                                                c.getId(), s.inputs().filedTaxYear())))
                                .mealsAndEntertainment(booked.business().get(INVESTMENT_MEALS_AND_ENTERTAINMENT))
                                .build())
                        .t5Slips(t5Slips)
                        .lifeInsurance(booked.lifeInsurance())
                        .dividendsReceived(allDividendsReceived)
                        .notAtArmsLengthPersons(
                                received.isEmpty()
                                        ? List.of()
                                        : associations.notAtArmsLengthPersons(c.getId(), s.taxYear()))
                        .dividendsPaid(s.dividendsDeclared())
                        .excessiveDesignationClaims(s.excessiveDesignationClaims())
                        .windUp(windUps.get(c.getId()))
                        .capitalDividendAccountDays(
                                getRequired(cdaDays, c.getId()).days())
                        .balanceSheet(s.findBalanceSheet().orElse(null))
                        .opening(s.taxRequestOpening())
                        .openingSafeIncome(s.safeIncomeOnHand())
                        .instalments(c.findInstalments().orElse(null))
                        .subsidiaryDistributions(distributedTo(
                                c, corporations, counterparties, windUps, events, rules::substantiallyAllPropertyShare))
                        .build();
                // Its statements booked its sales' losses in full when sold: before s. 40(3.4)(a) suspended one, and
                // with
                // none (b) realizes later, and before s. 112(3)(b) took the dividends received on the shares off one,
                // its
                // sales' and its closing corporations' shares'; its sales' gains from the cost it paid, without what
                // another owner's superficial loss added to it (s. 53(1)(f)).
                corporateYear = corporateYear.withDisposalsOnTheStatements(corporateYear
                        .disposalsOnTheStatements()
                        .plus(s.run().costAddedSold())
                        .minus(s.run().superficialLosses())
                        .minus(s.run().lessDividendsReceived())
                        .minus(booked.sharesLessDividendsReceived()
                                .minus(booked.sharesLessDividendsReceivedFrom(windUps.keySet()))));
                built.add(corporateYear);
                byId.put(c.getId(), corporateYear);
            }
            built.addAll(standIns(groups, counterparties));
            if (!groups.across().isEmpty()) {
                var acrossRows = filedAcross(groups, counterparties);
                built.addAll(acrossRows);
                if (!acrossRows.isEmpty()) {
                    var filedAcrossById =
                            acrossRows.stream().collect(Collectors.toMap(CorporateTaxYear::getId, r -> r, (a, b) -> b));
                    for (int i = 0; i < built.size(); i++) {
                        var cy = built.get(i);
                        if (!byId.containsKey(cy.getId())
                                || cy.getSubsidiaryDistributions().isEmpty()) {
                            continue;
                        }
                        boolean anySameYearInRequest = cy.getSubsidiaryDistributions().stream()
                                .anyMatch(d -> inTaxYear(filedAcrossById.get(d.getCorporationId()), year, d));
                        if (!anySameYearInRequest) {
                            continue;
                        }
                        // Subsidiary closed its winding-up year earlier in the same calendar year and that same
                        // taxation
                        // year is present via filedAcross for Schedule 23 (without windUp): KnownCorporations requires
                        // transferred to be omitted for that year, so pass the transfer via receivedOnWindingUp
                        // instead.
                        // Where the subsidiary had a second taxation year that wound up later, filedAcross holds its
                        // first
                        // year, so d keeps transferred.
                        var distributions = new ArrayList<SubsidiaryPropertyDistributed>(
                                cy.getSubsidiaryDistributions().size());
                        var receivedAcross = new ArrayList<>(cy.getReceivedOnWindingUp());
                        for (var d : cy.getSubsidiaryDistributions()) {
                            if (inTaxYear(filedAcrossById.get(d.getCorporationId()), year, d)) {
                                distributions.add(d.withTransferred(null));
                                receivedAcross.add(ReceivedOnWindingUp.from(
                                        d,
                                        cy,
                                        year,
                                        lossYear -> lawChanges.capitalGainsInclusionRate(
                                                lossYear, rules.lawInclusionRate(year))));
                            } else {
                                distributions.add(d);
                            }
                        }
                        var updated =
                                cy.withSubsidiaryDistributions(distributions).withReceivedOnWindingUp(receivedAcross);
                        built.set(i, updated);
                        byId.put(updated.getId(), updated);
                    }
                }
            }
            if (built.size() > corporations.size() && !groups.order().isEmpty()) {
                var rowsById = new LinkedHashMap<CorporationId, CorporateTaxYear>(built.size());
                for (var cy : built) {
                    rowsById.put(cy.getId(), cy);
                }
                built.clear();
                for (var id : groups.order()) {
                    var cy = rowsById.remove(id);
                    if (cy != null) {
                        built.add(cy);
                    }
                }
                built.addAll(rowsById.values());
            }
            if (loanBook.isEmpty()) {
                request.corporations(built);
            } else {
                var withLoans = new ArrayList<CorporateTaxYear>(built.size());
                for (var cy : built) {
                    if (!byId.containsKey(cy.getId())) {
                        // A stand-in for the group's agreement (standIns), or a row filed earlier in the calendar year
                        // (filedAcross): its return is filed at its own year end.
                        withLoans.add(cy);
                        continue;
                    }
                    // A borrower outside the cohort (its year ending on another day) has no row here: the plan gives no
                    // corporation a personal services business, the row's own field aside, so it carries on none.
                    var openYear = getRequired(years, cy.getId());
                    var rows = loanBook.fromAssociatedCorporations(
                            cy.getId(), openYear.inputs().filedTaxYear(), borrowerId -> {
                                var borrower = byId.get(borrowerId);
                                return borrower != null && borrower.carriesOnPersonalServicesBusiness();
                            });
                    withLoans.add(rows.isEmpty() ? cy : cy.withFromAssociatedCorporations(rows));
                }
                request.corporations(withLoans);
            }
            return request.build();
        }
    }

    private static boolean inTaxYear(
            @Nullable CorporateTaxYear sub, Year year, SubsidiaryPropertyDistributed distribution) {
        if (distribution.findTransferred().isEmpty() || sub == null) {
            return false;
        }
        var calendar = TaxYear.calendar(year);
        LocalDate start = sub.findTaxYearStart().orElseGet(calendar::start);
        LocalDate end = sub.findTaxYearEnd().orElseGet(calendar::end);
        return TaxYear.builder().start(start).end(end).build().contains(distribution.getDistributionDate());
    }

    /**
     * The request's associated groups (T2 line 160; s. 256(1)) and, by group, those associated with one of its members
     * in the member's taxation year that aren't in the group (outside).
     *
     * @param names   each associated member's group, by name
     * @param outside by group, the request's corporations associated with a member in the member's year alone
     * @param across  by group, its members outside the cohort, their years ending in the calendar year on another day
     *     (each associated with a member in its own year, and it with them in theirs): Schedule 23's one agreement for
     *     the calendar year shares the limit with them, filed at each one's year end
     * @param order   the plan's order over the corporations in {@code across} and the cohort (empty where {@code across}
     *     is empty), so a cohort's request orders its members as the calendar year's request does
     */
    @Builder(toBuilder = true)
    record Groups(
            Map<CorporationId, String> names,
            Map<String, List<CorporationId>> outside,
            Map<String, List<CorporationId>> across,
            List<CorporationId> order) {
        Groups {
            names = unmodifiableMap(new LinkedHashMap<>(names));
            outside = unmodifiableMap(new LinkedHashMap<>(outside));
            across = unmodifiableMap(new LinkedHashMap<>(across));
            order = order == null ? List.of() : List.copyOf(order);
        }
    }

    /**
     * The calendar year's groups: each member's year ending in it (s. 249(1.1)), the group of each as its own year's
     * association has it (s. 125(2), (3): associated "in the taxation year", each its own). Where every member's year
     * is the same, its groups as the association calculator gives them for it. Otherwise two members are in one group
     * where each is associated with the other in its own year; a member associated with another in its own year alone
     * (the other's year, over other days, finding them not associated) has it outside its group, the other's own row
     * associated as its year has it (design: A's agreement names B; B's limit is $500,000 under s. 125(2), so B's
     * percentage in it gives B nothing and A's best agreement gives B 0%). Schedule 23 is one agreement for the
     * calendar year ("An associated CCPC that has more than one tax year ending in a calendar year must file an
     * agreement for each tax year ending in that calendar year").
     */
    static Groups groups(Year year, List<Corporation> corporations, Associations associations) {
        return groups(year, corporations, List.of(), associations);
    }

    /**
     * As {@link #groups(Year, List, Associations)}, the cohort's groups reaching {@code others} too: the plan's
     * corporations outside the cohort whose taxation years end in the calendar year on another day (closed earlier in
     * it, or not yet). Two are in one group where each is associated with the other in its own year, as within the
     * cohort; only the cohort's members are named, a group's members among {@code others} its {@code across}, and those
     * associated with a member in the member's year alone outside it as within the cohort.
     */
    static Groups groups(
            Year year, List<Corporation> corporations, List<Corporation> others, Associations associations) {
        var own = new LinkedHashMap<CorporationId, TaxYear>();
        corporations.forEach(c -> own.put(c.getId(), c.taxYearEndingIn(year)));
        var cohort = new HashSet<>(own.keySet());
        others.forEach(c -> own.put(c.getId(), c.taxYearEndingIn(year)));
        return groups(own, cohort, associations);
    }

    /**
     * The groups over these taxation years, each member's own: the cohort's members named, the rest reached as
     * {@link #groups(Year, List, List, Associations)} reaches the corporations outside a cohort. The years needn't end
     * in one calendar year: years open at a December 31 valued that day are grouped by their own, with the years the
     * others ended in the calendar year (DefaultCorporateProjector.valueOpenYears).
     *
     * @param own each corporation's taxation year, the cohort's first, in the plan's order
     * @param cohort the members named
     */
    static Groups groups(Map<CorporationId, TaxYear> own, Set<CorporationId> cohort, Associations associations) {
        var names = new LinkedHashMap<CorporationId, String>();
        if (cohort.size() == own.size() && own.values().stream().distinct().count() <= 1) {
            own.forEach((id, taxYear) -> associations.groupOf(id, taxYear).ifPresent(name -> names.put(id, name)));
            return Groups.builder()
                    .names(names)
                    .outside(Map.of())
                    .across(Map.of())
                    .build();
        }
        var associates = new LinkedHashMap<CorporationId, List<CorporationId>>();
        own.forEach((id, taxYear) -> associates.put(
                id,
                associations.associatesOf(id, taxYear).stream()
                        .filter(own::containsKey)
                        .toList()));
        var outside = new LinkedHashMap<String, List<CorporationId>>();
        var across = new LinkedHashMap<String, List<CorporationId>>();
        var placed = new HashSet<CorporationId>();
        for (var id : own.keySet()) {
            if (placed.contains(id) || !cohort.contains(id)) {
                continue;
            }
            var members = mutuallyAssociated(id, associates);
            placed.addAll(members);
            var beyond = own.keySet().stream()
                    .filter(other -> !members.contains(other)
                            && members.stream()
                                    .anyMatch(m -> getRequired(associates, m).contains(other)))
                    .toList();
            if (members.size() < 2 && beyond.isEmpty()) {
                continue;
            }
            var asGiven = members.stream()
                    .map(m -> associations.groupOf(m, getRequired(own, m)))
                    .distinct()
                    .toList();
            String name = beyond.isEmpty()
                            && asGiven.size() == 1
                            && asGiven.getFirst().isPresent()
                    ? asGiven.getFirst().get()
                    : String.join(
                            "+", members.stream().map(CorporationId::value).toList());
            members.stream().filter(cohort::contains).forEach(m -> names.put(m, name));
            if (!beyond.isEmpty()) {
                outside.put(name, beyond);
            }
            var beyondTheCohort =
                    members.stream().filter(m -> !cohort.contains(m)).toList();
            if (!beyondTheCohort.isEmpty()) {
                across.put(name, beyondTheCohort);
            }
        }
        return Groups.builder()
                .names(names)
                .outside(outside)
                .across(across)
                .order(across.isEmpty() ? List.of() : List.copyOf(own.keySet()))
                .build();
    }

    /**
     * Those reached from {@code start} by pairs each associated with the other in its own year, in the plan's order.
     * Closed transitively, which s. 256(2) gives only at a particular time: two associated with the same third
     * corporation at that time are associated with each other then, and each member's own year's answer already applies
     * it at every time in that year (the association calculator). So A with B and B with C, A and C associated in
     * neither A's year nor C's, puts the three in one agreement though s. 125(3)'s are "associated with each other in a
     * taxation year": conservative, B's limit shared with both as one, never more than an agreement could assign. Two
     * agreements, {A, B} and {B, C}, could each give B its whole share, which s. 125(3) doesn't allow one corporation
     * in a year.
     */
    private static List<CorporationId> mutuallyAssociated(
            CorporationId start, Map<CorporationId, List<CorporationId>> associates) {
        var reached = new LinkedHashSet<CorporationId>();
        var pending = new ArrayList<>(List.of(start));
        while (!pending.isEmpty()) {
            var id = pending.removeLast();
            if (reached.add(id)) {
                getRequired(associates, id).stream()
                        .filter(other -> getRequired(associates, other).contains(id))
                        .forEach(pending::add);
            }
        }
        return associates.keySet().stream().filter(reached::contains).toList();
    }

    /**
     * On its group's first member, the request's corporations associated with the group in a member's year alone, as
     * outside associates: their percentage nil, given (their limit is the $500,000 s. 125(2) gives one not associated
     * in its own year, so the agreement's share gives them nothing), their figures for s. 125(5.1)'s grinds as filed
     * for their years that ended in the preceding calendar year ((a)(iii), (b) E), never an open run's; none for
     * another member or a group with none outside.
     */
    static @Nullable OutsideAssociates outside(
            Groups groups, CorporationId id, Set<String> given, Counterparties counterparties) {
        var name = groups.names().get(id);
        if (name == null) {
            return null;
        }
        var beyond = groups.outside().getOrDefault(name, List.of());
        var agreed = new ArrayList<CorporationId>();
        Rate share = Rate.ZERO;
        boolean shareKnown = true;
        // At the group's last close of the calendar year its members outside the cohort are rows (filedAcross), none
        // an outside associate with a percentage given.
        var across = lastClose(groups, name, counterparties)
                ? List.<CorporationId>of()
                : groups.across().getOrDefault(name, List.of());
        for (var other : across) {
            var its = counterparties.agreedShare(other);
            if (its.isPresent()) {
                agreed.add(other);
                share = share.plus(its.get());
            } else if (counterparties.isPrePlan(other)) {
                agreed.add(other);
                shareKnown = false;
            }
        }
        if ((beyond.isEmpty() && agreed.isEmpty()) || !given.add(name)) {
            return null;
        }
        var all = new ArrayList<>(beyond);
        all.addAll(agreed);
        return OutsideAssociates.builder()
                .businessLimitShare(shareKnown ? share : null)
                .adjustedAggregateInvestmentIncome(all.stream()
                        .map(counterparties::filedAdjustedAggregateInvestmentIncome)
                        .collect(Money.summing()))
                .taxableCapital(
                        all.stream().map(counterparties::filedTaxableCapital).collect(Money.summing()))
                .taxableIncomeThisYear(sumOptional(all, counterparties::filedTaxableIncomeThisYear))
                .taxableCapitalThisYear(sumOptional(all, counterparties::filedTaxableCapitalThisYear))
                .taxableIncomeLastYear(sumOptional(all, counterparties::filedTaxableIncomeLastYear))
                .businessLimitLastYear(sumOptional(all, counterparties::filedBusinessLimitLastYear))
                .build();
    }

    private static @Nullable Money sumOptional(
            List<CorporationId> ids, Function<CorporationId, Optional<Money>> figure) {
        Money total = Money.ZERO;
        for (var id : ids) {
            var value = figure.apply(id);
            if (value.isEmpty()) {
                return null;
            }
            total = total.plus(value.get());
        }
        return total;
    }

    /**
     * The groups' members outside the cohort with no agreed share (the plan's first run, before they close): each a
     * stand-in row in its group, so the agreement the calculator chooses reads its business income beside the cohort's
     * (Schedule 23's one agreement for the calendar year, s. 125(3)). None where every one has its share or filed
     * before the plan.
     */
    static List<CorporateTaxYear> standIns(Groups groups, Counterparties counterparties) {
        var rows = new ArrayList<CorporateTaxYear>();
        groups.across().forEach((name, members) -> {
            for (var id : members) {
                if (counterparties.agreedShare(id).isEmpty() && !counterparties.isPrePlan(id)) {
                    rows.add(counterparties.standIn(id).toBuilder()
                            .associatedGroup(name)
                            .build());
                }
            }
        });
        return rows;
    }

    /**
     * Whether the cohort's close is the group's last of the calendar year: every member of the group outside the cohort
     * closed its year ending in it earlier (each has its row as filed). The agreement is then the one every member
     * files (Schedule 23, line 050: one for the calendar year; s. 125(3)), chosen with every member's year as it ended.
     */
    static boolean lastClose(Groups groups, String name, Counterparties counterparties) {
        var members = groups.across().getOrDefault(name, List.of());
        if (members.isEmpty()) {
            return false;
        }
        for (var id : members) {
            if (counterparties.filedRow(id).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * At a group's last close of the calendar year ({@link #lastClose}), its members outside the cohort as rows of the
     * request, each as it filed its year earlier in the calendar year: in the group under the cohort's name for it, and
     * without the outside associates its own cohort's first member carried (the cohort's first member carries the
     * group's, one member of a group giving them). The calculator's agreement over them and the cohort's rows is the
     * one the cohort files on; a member filed earlier whose return it moves is reassessed
     * (CorporateReworks.reassessGroupAcross). None for a group with a member still to close.
     */
    static List<CorporateTaxYear> filedAcross(Groups groups, Counterparties counterparties) {
        var rows = new ArrayList<CorporateTaxYear>();
        groups.across().forEach((name, members) -> {
            if (lastClose(groups, name, counterparties)) {
                for (var id : members) {
                    rows.add(counterparties.filedRow(id).orElseThrow().toBuilder()
                            .associatedGroup(name)
                            .outsideAssociates(null)
                            .build());
                }
            }
        });
        return rows;
    }

    /**
     * The calculator's answer for the cohort alone: the stand-ins' rows (standIns) and the rows filed earlier in the
     * calendar year (filedAcross) are the group's agreement's inputs, their own returns filed at their own year ends.
     */
    static CorporateTaxResponse cohortsOwn(CorporateTaxResponse answered, Map<CorporationId, ?> cohort) {
        if (cohort.keySet().containsAll(answered.corporations().keySet())) {
            return answered;
        }
        var own = new LinkedHashMap<CorporationId, CorporateTax>();
        answered.corporations().forEach((id, tax) -> {
            if (cohort.containsKey(id)) {
                own.put(id, tax);
            }
        });
        var changes = new LinkedHashMap<>(answered.openingChanges());
        changes.keySet().retainAll(cohort.keySet());
        return answered.toBuilder().corporations(own).openingChanges(changes).build();
    }

    /**
     * The holder's dividends from the payer as Schedule 3's rows: whether they're from a connected corporation is
     * decided at the time of each (s. 186(2), (4): "at that time"), so each takes the payer's shareholdings on its day,
     * the dividends paid while the shareholdings are the same on one row; none paid, those on January 1.
     */
    private static List<TaxableDividendReceived> receivedFrom(
            CorporationId payerId,
            List<CorporateFlow> paid,
            TaxYear taxYear,
            Associations associations,
            Dividends dividends,
            boolean byDay) {
        // Where s. 55(2) can apply, a row a day too: its gain is realized on the day of the dividend (Folio S3-F2-C1
        // ¶1.31.1), the safe income taken by the dividends in the order they're paid (the calculator's).
        var groups = new LinkedHashMap<ReceivedRow, List<CorporateFlow.Dividend>>();
        for (var flow : paid) {
            if (flow instanceof CorporateFlow.Dividend d) {
                associations
                        .valuedShareholdingsOn(payerId, d.date())
                        .ifPresent(held -> groups.computeIfAbsent(
                                        ReceivedRow.builder()
                                                .held(held)
                                                .day(byDay ? d.date() : null)
                                                .build(),
                                        _ -> new ArrayList<>())
                                .add(d));
            }
        }
        if (groups.size() > 1) {
            var ordered = new ArrayList<>(groups.entrySet());
            if (byDay) {
                ordered.sort(Comparator.comparing(e -> requireNonNull(e.getKey().day())));
            }
            var rows = new ArrayList<TaxableDividendReceived>();
            for (var e : ordered) {
                Dividends rowDivs = OpenCorporateYear.designated(e.getValue());
                rows.add(row(payerId, e.getKey().held(), rowDivs).toBuilder()
                        .receivedOn(e.getKey().day())
                        .build());
            }
            return rows;
        }
        if (groups.size() == 1) {
            var only = groups.keySet().iterator().next();
            return List.of(row(payerId, only.held(), dividends).toBuilder()
                    .receivedOn(only.day())
                    .build());
        }
        return associations
                .valuedShareholdingsOn(payerId, taxYear.start())
                .map(held -> List.of(row(payerId, held, dividends)))
                .orElse(List.of());
    }

    /**
     * The holder's dividends from a payer outside the cohort, of one of the payer's taxation years, as Schedule 3's
     * rows: the payer's row isn't in the request (its year ends on another day), so each carries the payer's figures
     * for that year (s. 186(1)(b): "its taxation year in which it paid the dividend"; column D, a line for each of the
     * payer's tax years) and its dividends as received, the payer's elections applied (s. 184(3)(d)(ii), s.
     * 185.1(2)(c)); connected or not at the time of each (s. 186(4)), so those paid under the same shareholdings on
     * one row. None where it paid no dividend.
     */
    static List<TaxableDividendReceived> receivedAcross(PaidAcross paid, Associations associations) {
        var safeByDay = paid.safeIncomeByDay();
        var groups = new LinkedHashMap<ReceivedRow, List<CorporateFlow.Dividend>>();
        for (var flow : paid.flows()) {
            if (flow instanceof CorporateFlow.Dividend d) {
                var day = safeByDay != null && d.type() != DividendType.CAPITAL ? d.date() : null;
                associations
                        .valuedShareholdingsOn(paid.payerId(), d.date())
                        .ifPresent(held -> groups.computeIfAbsent(
                                        ReceivedRow.builder()
                                                .held(held)
                                                .day(day)
                                                .build(),
                                        _ -> new ArrayList<>())
                                .add(d));
            }
        }
        var entries = new ArrayList<>(groups.entrySet());
        if (safeByDay != null) {
            entries.sort(Comparator.comparing(
                    e -> e.getKey().day() == null ? LocalDate.MAX : e.getKey().day()));
        }
        var rows = new ArrayList<TaxableDividendReceived>();
        var figures = paid.figures().withTaxYearEnd(paid.payerYear().end());
        for (var entry : entries) {
            var key = entry.getKey();
            var builder = row(paid.payerId(), key.held(), asReceived(entry.getValue())).toBuilder()
                    .payer(figures);
            if (key.day() != null && safeByDay != null) {
                builder.receivedOn(key.day()).safeIncome(safeByDay.getOrDefault(key.day(), Money.ZERO));
            }
            rows.add(builder.build());
        }
        return rows;
    }

    /** Dividends by the type each is paid as: what the payer elected separate is non-eligible already. */
    static Dividends asReceived(List<CorporateFlow.Dividend> dividends) {
        var received = Dividends.NONE;
        for (var d : dividends) {
            received = received.plus(Dividends.of(d.type(), d.amount()));
        }
        return received;
    }

    /** The payer's shareholdings a row's dividends were paid under, and their day where the row is a day's. */
    @Builder
    private record ReceivedRow(Shareholdings held, @Nullable LocalDate day) {}

    /**
     * What its trusts designated to it under s. 104(19) as Schedule 3's rows: a row per trust, payer and the payer's
     * shareholdings on the payout's day (s. 186(4): connected "at that time", the trust among the holders), its
     * dividends the payouts' income by type, received on the payer's share (s. 104(19), 112(1)); the safe income on
     * hand attributable to them the calculator's, from the payer's account (s. 55(2)).
     */
    private static List<TaxableDividendReceived> fromTrusts(
            OpenCorporateYear year, Associations associations, Counterparties counterparties) {
        var byRow = new LinkedHashMap<FromTrustRow, Dividends>();
        for (var flow : year.run().booked().fromTrusts()) {
            if (flow.character() == TaxCharacter.NON_TAXABLE || !flow.income().isPositive()) {
                continue;
            }
            // Booked among the dividends received (Amount A), so a row of its own: a payer closed in the year by the
            // payout's day as its shareholdings at the year's start, as receivedFrom takes them; it paid in the year,
            // so it existed then.
            LocalDate paidOn = flow.paidDate();
            var held = associations
                    .valuedShareholdingsOn(flow.payerId(), paidOn)
                    .or(() -> associations.valuedShareholdings(flow.payerId(), Year.from(paidOn)))
                    .orElseThrow(() -> new IllegalStateException("No shareholdings of " + flow.payerId() + " in "
                            + Year.from(paidOn) + " for its dividend designated by " + flow.trustId()));
            var trustPayer = counterparties.trustPayer(flow.payerId(), paidOn).orElse(null);
            var row = FromTrustRow.builder()
                    .trustId(flow.trustId())
                    .payerId(flow.payerId())
                    .held(held)
                    .payer(trustPayer)
                    .build();
            var dividends = flow.type() == DividendType.ELIGIBLE
                    ? Dividends.builder()
                            .capital(Money.ZERO)
                            .eligible(flow.income())
                            .nonEligible(Money.ZERO)
                            .build()
                    : Dividends.builder()
                            .capital(Money.ZERO)
                            .eligible(Money.ZERO)
                            .nonEligible(flow.income())
                            .build();
            byRow.merge(row, dividends, Dividends::plus);
        }
        var rows = new ArrayList<TaxableDividendReceived>();
        byRow.forEach((row, dividends) -> {
            var tp = row.payer();
            var builder = row(row.payerId(), row.held(), dividends).toBuilder()
                    .designatedByTrustId(row.trustId())
                    .payer(tp == null ? null : tp.payer());
            if (tp != null && tp.openingSafeIncome() != null) {
                Money taxable = dividends.eligible().plus(dividends.nonEligible());
                if (taxable.isPositive()) {
                    builder.safeIncome(SafeIncome.trustPart(
                            tp.openingSafeIncome(), taxable, tp.payer().getTaxableDividendsPaid()));
                }
            }
            rows.add(builder.build());
        });
        return rows;
    }

    /**
     * The dividends its trusts designated to it under s. 104(19) out of their investments' income (T3 slip boxes 49 and
     * 23) as Schedule 3's rows, a trust's investments a row: listed payers it isn't connected with (s. 186(1)(a)), the
     * trust's investments named as an account's are (portfolioDividends).
     */
    private static List<TaxableDividendReceived> fromTrustInvestments(OpenCorporateYear year) {
        var byTrust = new LinkedHashMap<InvestmentsRow, Dividends>();
        for (var flow : year.run().booked().fromTrustInvestments()) {
            var dividends = switch (flow.character()) {
                case ELIGIBLE_DIVIDEND -> Dividends.of(DividendType.ELIGIBLE, flow.amount());
                case NON_ELIGIBLE_DIVIDEND -> Dividends.of(DividendType.NON_ELIGIBLE, flow.amount());
                default -> null;
            };
            if (dividends != null) {
                byTrust.merge(
                        InvestmentsRow.builder()
                                .trustId(flow.trustId())
                                .accountId(flow.accountId())
                                .build(),
                        dividends,
                        Dividends::plus);
            }
        }
        var rows = new ArrayList<TaxableDividendReceived>();
        byTrust.forEach((row, dividends) -> rows.add(TaxableDividendReceived.builder()
                .fromCorporationId(CorporationId.of(row.accountId().value()))
                .designatedByTrustId(row.trustId())
                .dividends(dividends)
                .build()));
        return rows;
    }

    /** A Schedule 3 row of what a trust designated to it out of its investments' income: the trust's investments. */
    @Builder
    private record InvestmentsRow(TrustId trustId, AccountId accountId) {}

    /** A Schedule 3 row of what a trust designated to it: the trust, the payer, its shareholdings and payer year. */
    @Builder
    private record FromTrustRow(
            TrustId trustId, CorporationId payerId, Shareholdings held, Counterparties.@Nullable TrustPayer payer) {}

    /**
     * Its accounts' dividends as Schedule 3's rows from payers it isn't connected with, an account's T5 a row: the
     * account names the payer, outside the request (no account id is a corporation's, UniqueAccountIds).
     */
    private static List<TaxableDividendReceived> portfolioDividends(OpenCorporateYear year) {
        return year.run().dividendsByAccount().entrySet().stream()
                .map(e -> TaxableDividendReceived.builder()
                        .fromCorporationId(CorporationId.of(e.getKey().value()))
                        .dividends(e.getValue())
                        .build())
                .toList();
    }

    private static TaxableDividendReceived row(CorporationId payerId, Shareholdings held, Dividends dividends) {
        return TaxableDividendReceived.builder()
                .fromCorporationId(payerId)
                .payerShareholdings(held)
                .dividends(dividends)
                .build();
    }

    /**
     * The plan's corporations closing in the year wound up into this one under s. 88(1) (the parent their wind-ups'
     * shares give, WindUpYear.findParent) that pay it up what they have on the closing day: all their property
     * distributed to it then (Income Tax Regulations s. 5301(6)).
     */
    private static List<SubsidiaryPropertyDistributed> distributedTo(
            Corporation parent,
            List<Corporation> corporations,
            Counterparties counterparties,
            Map<CorporationId, WindUpYear> windUps,
            LifeEvents events,
            Function<Year, Ratio> substantiallyAll) {
        var distributed = new ArrayList<SubsidiaryPropertyDistributed>();
        for (var c : corporations) {
            events.findClosing(c.getId())
                    .filter(day -> counterparties.taxYear(c.getId()).contains(day))
                    .filter(_ -> windUps.containsKey(c.getId())
                            && getRequired(windUps, c.getId())
                                    .findParent()
                                    .filter(parent.getId()::equals)
                                    .isPresent())
                    .filter(day -> c.isDistributedOnWindingUp()
                            || counterparties.distributedSubstantiallyAllTo(
                                    c.getId(), parent.getId(), substantiallyAll.apply(Year.from(day))))
                    .ifPresent(day -> distributed.add(SubsidiaryPropertyDistributed.builder()
                            .corporationId(c.getId())
                            .distributionDate(day)
                            .build()));
        }
        distributed.addAll(counterparties.distributedAcrossTo(parent.getId()));
        return distributed;
    }

    /**
     * As filed: what a closing corporation paid up among its dividends paid and its holders' dividends received (on
     * their last row from it, at the day's shareholdings), as the year's later reworks take them, no longer worked out,
     * and what the subsidiaries wound up into a parent passed to it as its return took them (s. 88(1)(e.2), (1.1),
     * (1.2)), so a year answered again files the same.
     */
    static CorporateTaxRequest filed(
            CorporateTaxRequest request,
            Map<CorporationId, OpenCorporateYear> years,
            Counterparties counterparties,
            CorporateTaxResponse answered) {
        var closing = request.getCorporations().stream()
                .filter(c -> c.findWindUp().isPresent())
                .map(CorporateTaxYear::getId)
                .toList();
        var closingSet = Set.copyOf(closing);
        var across = counterparties.groupsAcross();
        var rows = across.isEmpty()
                ? request.getCorporations()
                : agreedAcross(request.getCorporations(), years, across.get(), counterparties);
        return request.withCorporations(rows.stream()
                .map(c -> c.withDividendsReceived(paidUpReceived(c, closing, counterparties)))
                .map(c -> restoreWindUpSharesAndCda(c, closingSet, years, answered))
                .map(c -> c.findWindUp().isEmpty()
                        ? c
                        : c.withWindUp(null)
                                .withDividendsPaid(getRequired(years, c.getId()).dividendsDesignated()))
                .map(c -> c.withReceivedOnWindingUp(
                        getRequired(answered.corporations(), c.getId()).receivedOnWindingUp()))
                .toList());
    }

    /**
     * Restores the share gains/losses, s. 112(3)(b) statement reductions, and winding-up capital-dividend CDA days
     * that {@link RequestBuilder#request} left for {@code WindingUp} to add while {@code windUp} was present, now that {@link #filed}
     * strips {@code windUp}.
     */
    private static CorporateTaxYear restoreWindUpSharesAndCda(
            CorporateTaxYear c,
            Set<CorporationId> closing,
            Map<CorporationId, OpenCorporateYear> years,
            CorporateTaxResponse answered) {
        if (closing.isEmpty() || !years.containsKey(c.getId())) {
            return c;
        }
        var s = getRequired(years, c.getId());
        var booked = s.run().booked();
        Money sharesGains = booked.sharesGainsFrom(closing);
        Money sharesLess = booked.sharesLessDividendsReceivedFrom(closing);
        CorporateTaxYear restored = c;
        if (!sharesGains.isZero() || !sharesLess.isZero()) {
            restored = restored.withInvestmentIncome(restored.getInvestmentIncome().toBuilder()
                            .capitalGains(
                                    s.run().capitalGainsOrLossesWithoutT5().plus(booked.realEstateCapitalGains()))
                            .schedule6(s.run().schedule6())
                            .build())
                    .withDisposalsOnTheStatements(restored.disposalsOnTheStatements()
                            .plus(sharesGains)
                            .minus(sharesLess));
        }
        var extraCda = new ArrayList<>(restored.getCapitalDividendAccountDays());
        boolean addedCda = false;
        for (var payer : closing) {
            var payerTax = answered.corporations().get(payer);
            if (payerTax == null) {
                continue;
            }
            var windUp = payerTax.findWindUp().orElse(null);
            if (windUp == null) {
                continue;
            }
            for (var h : windUp.shareholders()) {
                if (h.corporationId().equals(c.getId()) && h.capitalDividend().isPositive()) {
                    LocalDate payerEnd = years.containsKey(payer)
                            ? getRequired(years, payer).taxYear().end()
                            : s.taxYear().end();
                    if (s.taxYear().contains(payerEnd)) {
                        extraCda.add(CdaDay.builder()
                                .date(payerEnd)
                                .capitalDividendsReceived(h.capitalDividend())
                                .build());
                        addedCda = true;
                    }
                }
            }
        }
        return addedCda ? restored.withCapitalDividendAccountDays(extraCda) : restored;
    }

    /**
     * The cohort's rows as filed where its groups reach beyond it: the stand-ins' rows and those filed earlier in the
     * calendar year (filedAcross, each filed at its own year end already) dropped, and the outside
     * associates of a group with members outside the cohort as those associated in a member's year alone have them
     * (outside), the others' shares and figures left out. Each member's row is filed at its own year end; the calendar
     * year's request holds every member's (CorporateReworks.file), the group's limit shared among them by the agreement
     * each answered.
     */
    private static List<CorporateTaxYear> agreedAcross(
            List<CorporateTaxYear> rows,
            Map<CorporationId, OpenCorporateYear> years,
            Groups groups,
            Counterparties counterparties) {
        var oneSided = groups.toBuilder().across(Map.of()).build();
        var given = new HashSet<String>();
        var filed = new ArrayList<CorporateTaxYear>();
        for (var row : rows) {
            if (!years.containsKey(row.getId())) {
                continue;
            }
            String name = row.getAssociatedGroup();
            if (name != null
                    && groups.across().containsKey(name)
                    && row.findOutsideAssociates().isPresent()) {
                row = row.withOutsideAssociates(outside(oneSided, row.getId(), given, counterparties));
            }
            filed.add(row);
        }
        return filed;
    }

    /**
     * The cohort's request as filed with its groups' members outside the cohort as the rounds' request held them
     * ({@code asked}): each row's outside associates as asked (those with an agreed share among them) and the
     * stand-ins' rows after the cohort's. The request filed leaves them out (agreedAcross: the calendar year's request
     * holds every member's own row once each has closed); a call made with the cohort's alone before then needs them, a
     * member's group being more than the cohort's rows (s. 125(3)) and its s. 129(6) payer one of them ("with which the
     * recipient corporation was associated in any particular taxation year": the recipient's). The request given where
     * it holds them already (no group reaching beyond the cohort).
     */
    static CorporateTaxRequest withAcross(CorporateTaxRequest filed, CorporateTaxRequest asked) {
        var askedById = new LinkedHashMap<CorporationId, CorporateTaxYear>();
        asked.getCorporations().forEach(a -> askedById.put(a.getId(), a));
        var rows = new ArrayList<CorporateTaxYear>();
        boolean same = true;
        for (var row : filed.getCorporations()) {
            var a = askedById.remove(row.getId());
            var outside = a == null ? null : a.findOutsideAssociates().orElse(null);
            if (!Objects.equals(outside, row.findOutsideAssociates().orElse(null))) {
                row = row.withOutsideAssociates(outside);
                same = false;
            }
            rows.add(row);
        }
        if (askedById.isEmpty() && same) {
            return filed;
        }
        rows.addAll(askedById.values());
        return filed.withCorporations(rows);
    }

    /** Its dividends received, each closing payer's paid up to it on its last row from that payer. */
    private static List<TaxableDividendReceived> paidUpReceived(
            CorporateTaxYear c, List<CorporationId> closing, Counterparties counterparties) {
        var received = new ArrayList<>(c.getDividendsReceived());
        for (var payerId : closing) {
            if (counterparties.paidUpDayTo(payerId, c.getId()).isEmpty()) {
                continue;
            }
            int k = lastFrom(received, payerId);
            if (k >= 0) {
                var row = received.get(k);
                received.set(
                        k, row.withDividends(row.getDividends().plus(counterparties.paidUpTo(payerId, c.getId()))));
            }
        }
        return received;
    }

    /**
     * The year as asked, one the calculator takes as sent (as JSON too): the year as filed with each closing
     * corporation's wind-up and its dividends paid as {@code asked} gives them, its holders' last rows from it as
     * asked too, and nothing passed on a winding-up given, which the calculator works from the wind-ups itself.
     */
    static CorporateTaxRequest asAsked(CorporateTaxRequest filed, CorporateTaxRequest asked) {
        return asAsked(filed, filed, asked);
    }

    /**
     * As {@link #asAsked(CorporateTaxRequest, CorporateTaxRequest)}, preserving later reworks applied to {@code filed}
     * after {@code previousFiled} by reverting only the wind-up delta between {@code previousFiled} and {@code asked}.
     */
    static CorporateTaxRequest asAsked(
            CorporateTaxRequest filed, CorporateTaxRequest previousFiled, CorporateTaxRequest asked) {
        var closing = asked.getCorporations().stream()
                .filter(c -> c.findWindUp().isPresent())
                .map(CorporateTaxYear::getId)
                .toList();
        return filed.withCorporations(filed.getCorporations().stream()
                .map(c -> asked.getCorporations().stream()
                        .filter(a -> a.getId().equals(c.getId()))
                        .findFirst()
                        .map(a -> withWindUpSharesAndDividendsAsAsked(
                                c,
                                previousFiled.getCorporations().stream()
                                        .filter(p -> p.getId().equals(c.getId()))
                                        .findFirst()
                                        .orElse(c),
                                a,
                                closing))
                        .orElse(c))
                .map(c -> asked.getCorporations().stream()
                        .filter(a -> a.getId().equals(c.getId()))
                        .findFirst()
                        .flatMap(a -> a.findWindUp().map(w -> c.withWindUp(w).withDividendsPaid(a.getDividendsPaid())))
                        .orElse(c)
                        .withReceivedOnWindingUp(c.getReceivedOnWindingUp().stream()
                                .filter(r -> !closing.contains(r.subsidiary())
                                        && c.getSubsidiaryDistributions().stream()
                                                .noneMatch(d -> d.getCorporationId()
                                                                .equals(r.subsidiary())
                                                        && d.findTransferred().isPresent()))
                                .toList()))
                .toList());
    }

    /**
     * Reverts what {@link #filed} added for closing payers' wind-ups (last dividend rows from closing payers, share
     * gains/losses and s. 112(3)(b) statement reductions, and winding-up capital-dividend CDA days) using the delta
     * between {@code previousFiled} and {@code asked}, so {@code WindingUp} computes them once when {@code windUp} is
     * restored while keeping any later reworks on {@code filed}.
     */
    private static CorporateTaxYear withWindUpSharesAndDividendsAsAsked(
            CorporateTaxYear filed,
            CorporateTaxYear previousFiled,
            CorporateTaxYear asked,
            List<CorporationId> closing) {
        CorporateTaxYear result = filed.withDividendsReceived(lastRowsAsAsked(filed, asked, closing));
        if (closing.isEmpty()) {
            return result;
        }
        Money gainsDelta = previousFiled
                .getInvestmentIncome()
                .getCapitalGains()
                .minus(asked.getInvestmentIncome().getCapitalGains());
        Money statementsDelta = previousFiled.disposalsOnTheStatements().minus(asked.disposalsOnTheStatements());
        if (!gainsDelta.isZero() || !statementsDelta.isZero()) {
            var income = result.getInvestmentIncome();
            var prevParts = previousFiled.getInvestmentIncome().findSchedule6();
            var askedParts = asked.getInvestmentIncome().findSchedule6();
            T2Schedule6Parts updatedParts = income.findSchedule6().orElse(null);
            if (updatedParts != null && prevParts.isPresent() && askedParts.isPresent()) {
                Money sharesDelta =
                        prevParts.get().getShares().minus(askedParts.get().getShares());
                updatedParts = updatedParts.toBuilder()
                        .shares(updatedParts.getShares().minus(sharesDelta))
                        .build();
            }
            result = result.withInvestmentIncome(income.toBuilder()
                            .capitalGains(income.getCapitalGains().minus(gainsDelta))
                            .schedule6(updatedParts)
                            .build())
                    .withDisposalsOnTheStatements(
                            result.disposalsOnTheStatements().minus(statementsDelta));
        }
        var extraCda = new ArrayList<>(previousFiled.getCapitalDividendAccountDays());
        for (var d : asked.getCapitalDividendAccountDays()) {
            extraCda.remove(d);
        }
        if (!extraCda.isEmpty()) {
            var remaining = new ArrayList<>(result.getCapitalDividendAccountDays());
            for (var d : extraCda) {
                remaining.remove(d);
            }
            result = result.withCapitalDividendAccountDays(remaining);
        }
        return result;
    }

    /** Its dividends received as filed, its last row from each closing payer as {@code asked} gives it. */
    private static List<TaxableDividendReceived> lastRowsAsAsked(
            CorporateTaxYear filed, CorporateTaxYear asked, List<CorporationId> closing) {
        var received = new ArrayList<>(filed.getDividendsReceived());
        for (var payerId : closing) {
            int k = lastFrom(received, payerId);
            int a = lastFrom(asked.getDividendsReceived(), payerId);
            if (k >= 0 && a >= 0) {
                received.set(k, asked.getDividendsReceived().get(a));
            }
        }
        return received;
    }

    private static int lastFrom(List<TaxableDividendReceived> received, CorporationId payerId) {
        for (int k = received.size() - 1; k >= 0; k--) {
            if (received.get(k).getFromCorporationId().equals(payerId)) {
                return k;
            }
        }
        return -1;
    }

    static Map<CorporationId, CapitalDividendAccountDays> cdaDays(
            List<Corporation> corporations,
            Map<CorporationId, OpenCorporateYear> years,
            Counterparties counterparties,
            OwnershipGraph graph) {
        var past = new LinkedHashMap<CorporationId, CapitalDividendAccountDays>();
        for (var c : corporations) {
            var s = getRequired(years, c.getId());
            past.put(
                    c.getId(),
                    CapitalDividendAccountDays.of(
                            c.getId(),
                            s.bookedButPaidUp(),
                            paidUpForCda(c, corporations, counterparties, graph),
                            s.run().superficialLossesByDay(),
                            s.run().gainsBeforeStart()));
        }
        return past;
    }

    static List<CorporateFlow> paidUp(
            Corporation c, List<Corporation> corporations, Counterparties counterparties, OwnershipGraph graph) {
        var paid = new ArrayList<CorporateFlow>();
        for (var child : corporations) {
            if (graph.holders(child.getId()).contains(c.getId())) {
                paid.addAll(counterparties.paidTo(child.getId(), c.getId()));
            }
        }
        // Its payers outside the cohort, their years ending on another day: what each paid it in its year.
        var across = counterparties.paidAcrossTo(c.getId());
        for (int k = 0; k < across.size(); k++) {
            paid.addAll(across.get(k).flows());
        }
        return paid;
    }

    /**
     * Same as {@link #paidUp} but excludes paid-up flows from cohort payers winding up in this request, whose
     * winding-up capital dividends and share gains are added by {@code WindingUp}.
     */
    private static List<CorporateFlow> paidUpForCda(
            Corporation c, List<Corporation> corporations, Counterparties counterparties, OwnershipGraph graph) {
        var paid = new ArrayList<CorporateFlow>();
        for (var child : corporations) {
            if (graph.holders(child.getId()).contains(c.getId())) {
                paid.addAll(
                        counterparties.findWindUp(child.getId()).isPresent()
                                ? counterparties.paidButPaidUpTo(child.getId(), c.getId())
                                : counterparties.paidTo(child.getId(), c.getId()));
            }
        }
        var across = counterparties.paidAcrossTo(c.getId());
        for (int k = 0; k < across.size(); k++) {
            paid.addAll(across.get(k).flows());
        }
        return paid;
    }

    /**
     * A corporation's year as the corporate tax calculator takes it from the plan: who it is, its business income, its
     * last return. Alone in the request, it names no associated group: a group of one would be associated with
     * corporations the request doesn't hold, its limit nil without the agreement's percentage.
     */
    private static CorporateTaxYear corporateTaxYear(Corporation corporation, LocalDate startDate) {
        var builder = CorporateTaxYear.builder()
                .id(corporation.getId())
                .name(corporation.getName())
                .province(corporation.getProvince())
                .instalments(corporation.findInstalments().orElse(null))
                .activeBusinessIncome(Optional.ofNullable(corporation.getBusinessIncome())
                        .map(income -> income.getAmount().getValue())
                        .orElse(Money.ZERO))
                .opening(corporation
                        .findOpening()
                        .map(o -> o.withPrecedingCalendarYear(null))
                        .orElse(null));
        if (corporation.findTaxYearEnd().isPresent()) {
            var taxYear = corporation.taxYearContaining(startDate);
            builder.taxYearStart(taxYear.start()).taxYearEnd(taxYear.end());
        }
        return builder.build();
    }

    public static CorporateTaxRequest pageRequest(Corporation corporation, LocalDate startDate) {
        var taxYear = corporation.taxYearContaining(startDate);
        return CorporateTaxRequest.builder()
                .year(Year.from(taxYear.end()))
                .corporations(List.of(corporateTaxYear(corporation, startDate)))
                .build();
    }
}
