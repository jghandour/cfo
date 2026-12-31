package com.jagsits.financial.planning.projection;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.hst.HstCalculator;
import com.jagsits.financial.hst.HstRequest;
import com.jagsits.financial.planning.business.BusinessAccruals;
import com.jagsits.financial.planning.business.BusinessHstRequests;
import com.jagsits.financial.planning.business.Hst;
import com.jagsits.financial.planning.business.HstMethod;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.projector.HstRequests;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.business.Business;
import com.jagsits.financial.planning.person.Timeline;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.jspecify.annotations.Nullable;

/**
 * Coordinates HST quick-method and small-supplier associated-person thresholds (ETA s. 127(1), (2), (4), s. 148(1),
 * Streamlined Accounting (GST/HST) Regulations s. 2(3)(b)) across both sole proprietorships and corporations in the
 * plan, and computes each sole proprietorship's yearly HST via {@link HstMethod}.
 */
final class HstAssociates {

    private static final int QUARTERS = 4;

    private final List<Business> businesses;
    private final List<Business> hstBusinesses;
    private final List<Corporation> corporations;
    private final Timeline timeline;
    private final LifeEvents events;
    private final Market market;
    private final Associations associations;
    private final HstCalculator hstCalculator;
    private final HstMethod regular;
    private final HstMethod quick;
    private final LocalDate planEnd;
    private final Map<TaxYear, Map<PartyId, Set<PartyId>>> componentsByPeriod = new ConcurrentHashMap<>();

    private HstAssociates(
            List<Business> businesses,
            List<Corporation> corporations,
            Timeline timeline,
            LifeEvents events,
            Market market,
            Associations associations,
            HstCalculator hstCalculator) {
        this.businesses = List.copyOf(businesses);
        this.hstBusinesses = this.businesses.stream()
                .filter(b -> b.getBusinessIncome().getHst() != null)
                .toList();
        this.corporations = List.copyOf(corporations);
        this.timeline = requireNonNull(timeline);
        this.events = requireNonNull(events);
        this.market = requireNonNull(market);
        this.associations = requireNonNull(associations);
        this.hstCalculator = requireNonNull(hstCalculator);
        this.regular = HstMethod.Regular.builder().build();
        this.quick = HstMethod.Quick.builder().calculator(hstCalculator).build();
        this.planEnd = Years.lastDay(timeline.getLastYear());
    }

    static HstAssociates of(DatedPlan plan, Associations associations, HstCalculator hstCalculator) {
        return new HstAssociates(
                plan.request().getBusinesses(),
                plan.request().getCorporations(),
                plan.timeline(),
                plan.events(),
                plan.market(),
                associations,
                hstCalculator);
    }

    boolean hasBusinessHst() {
        return !hstBusinesses.isEmpty();
    }

    /**
     * Associated sole proprietorships' supplies and tax in their last calendar fiscal year ending in {@code threshold}
     * for {@code corporationId} (ETA s. 127(2), (4); Streamlined Accounting (GST/HST) Regulations s. 2(3)(b)).
     */
    HstMethod.AssociateSupply forCorporation(CorporationId corporationId, TaxYear threshold) {
        if (hstBusinesses.isEmpty()) {
            return HstMethod.AssociateSupply.NONE;
        }
        var lastCal = lastCalendarEndingIn(threshold);
        var component = componentAt(lastCal, corporationId);
        var priorCal = TaxYear.calendar(Year.from(lastCal.end()).minusYears(1));
        var total = HstMethod.AssociateSupply.NONE;
        for (var business : hstBusinesses) {
            if (!component.contains(business.getOwnerId())) {
                continue;
            }
            var req = BusinessHstRequests.ofFiscalYear(
                    business, provinceOf(business, lastCal.end()), lastCal, priorCal, closesOf(business), market);
            if (req.isPresent()) {
                total = total.plus(BusinessHstRequests.asAssociate(req.get(), lastCal, hstCalculator));
            }
        }
        return total;
    }

    /**
     * Associated sole proprietorships' full-year supplies for {@code corporation} for {@code FromPlan}'s HST page
     * request (matching {@link HstRequests#pageRequest}).
     */
    HstMethod.AssociateSupply forCorporationPage(Corporation corporation, Year year) {
        if (hstBusinesses.isEmpty()) {
            return HstMethod.AssociateSupply.NONE;
        }
        var threshold = corporation.taxYearEndingIn(year.minusYears(1));
        var component = componentAt(threshold, corporation.getId());
        var lastCal = lastCalendarEndingIn(threshold);
        var priorCal = TaxYear.calendar(Year.from(lastCal.end()).minusYears(1));
        var total = HstMethod.AssociateSupply.NONE;
        for (var business : hstBusinesses) {
            if (!component.contains(business.getOwnerId())) {
                continue;
            }
            var req =
                    BusinessHstRequests.whole(business, provinceOf(business, lastCal.end()), lastCal, priorCal, market);
            if (req.isPresent()) {
                total = total.plus(BusinessHstRequests.asAssociate(req.get(), hstCalculator));
            }
        }
        return total;
    }

    /** Associated sole proprietorships' supplies by calendar quarter in {@code calendarYear} (ETA s. 148(1)). */
    List<Money> forCorporationPageQuarters(Corporation corporation, Year firstYear, Year calendarYear) {
        if (hstBusinesses.isEmpty()) {
            return List.of();
        }
        var threshold = corporation.taxYearEndingIn(firstYear.minusYears(1));
        var component = componentAt(threshold, corporation.getId());
        var calYear = TaxYear.calendar(calendarYear);
        var priorCal = TaxYear.calendar(calendarYear.minusYears(1));
        var quarters = new Money[] {Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO};
        boolean any = false;
        for (var business : hstBusinesses) {
            if (!component.contains(business.getOwnerId())) {
                continue;
            }
            var req =
                    BusinessHstRequests.whole(business, provinceOf(business, calYear.end()), calYear, priorCal, market);
            if (req.isPresent()) {
                var q = BusinessHstRequests.byQuarter(req.get(), req.get().getSales());
                IntStream.range(0, QUARTERS).forEach(i -> quarters[i] = quarters[i].plus(q.get(i)));
                any = true;
            }
        }
        return any ? List.of(quarters) : List.of();
    }

    /** Computes a sole proprietorship's HST for calendar fiscal year {@code taxYear}. */
    HstMethod.Kept forBusiness(
            Business business,
            TaxYear taxYear,
            Money businessIncome,
            LocalDate closes,
            HstMethod.@Nullable Carry carried) {
        var income = business.getBusinessIncome();
        if (income.getHst() == null || income.getAmount().getValue().isZero()) {
            return HstMethod.Kept.NONE;
        }
        Money fiscalYear = BusinessAccruals.fiscalYearIncome(business, closes, taxYear, market);
        if (fiscalYear.isZero()) {
            return HstMethod.Kept.NONE;
        }
        Province province = provinceOf(business, taxYear.end());
        Year year = Year.from(taxYear.end());
        TaxYear lastYear = TaxYear.calendar(year.minusYears(1));
        TaxYear yearBefore = TaxYear.calendar(year.minusYears(2));
        HstRequest asked = businessRequest(business, province, taxYear, lastYear, closes);
        Hst.Method method = income.getHst().methodIn(year);
        if (method == Hst.Method.REGULAR) {
            var comparison = hstCalculator.compare(asked);
            var kept = regular.kept(
                    HstMethod.Requests.builder()
                            .year(asked)
                            .lastYear(() -> businessRequest(business, province, lastYear, yearBefore, closes))
                            .yearBefore(() -> businessRequest(
                                    business, province, yearBefore, TaxYear.calendar(year.minusYears(3)), closes))
                            .build(),
                    carried);
            return kept.toBuilder()
                    .collected(comparison.regular().collected())
                    .tables(comparison.engine().tablesUsed())
                    .build();
        }
        var associates = associatesForBusiness(business, lastYear);
        return quick.kept(
                        HstMethod.Requests.builder()
                                .year(BusinessHstRequests.withAssociates(asked, associates))
                                .lastYear(() -> businessRequest(business, province, lastYear, yearBefore, closes))
                                .yearBefore(() -> businessRequest(
                                        business, province, yearBefore, TaxYear.calendar(year.minusYears(3)), closes))
                                .build(),
                        carried)
                .fromStart(businessIncome.shareOf(fiscalYear));
    }

    private HstMethod.AssociateSupply associatesForBusiness(Business business, TaxYear threshold) {
        var component = componentAt(threshold, business.getOwnerId());
        var priorCal = TaxYear.calendar(Year.from(threshold.end()).minusYears(1));
        var total = HstMethod.AssociateSupply.NONE;
        // Owner's other proprietorships (same person, ETA s. 123(1)) and associated persons' proprietorships (s. 127).
        for (var other : hstBusinesses) {
            if (other.getId().equals(business.getId()) || !component.contains(other.getOwnerId())) {
                continue;
            }
            var req = BusinessHstRequests.ofFiscalYear(
                    other, provinceOf(other, threshold.end()), threshold, priorCal, closesOf(other), market);
            if (req.isPresent()) {
                total = total.plus(BusinessHstRequests.asAssociate(req.get(), hstCalculator));
            }
        }
        // Associated corporations (ETA s. 127(2), (4)), each in its last fiscal year ending in threshold (s. 2(3)(b)),
        // testing association at the end of that associate's own last fiscal year and annualizing by its days.
        for (var corp : corporations) {
            var last = HstRequests.lastFiscalYearPeriodEndingIn(
                            corp, threshold, events.findLastDay(corp.getId()).orElse(null))
                    .orElse(null);
            if (last == null || !componentAt(last, business.getOwnerId()).contains(corp.getId())) {
                continue;
            }
            var req = HstRequests.ofFiscalYear(corp, last, last.end(), market);
            if (req.isPresent()) {
                total = total.plus(BusinessHstRequests.asAssociate(req.get(), last, hstCalculator));
            }
        }
        return total;
    }

    private HstRequest businessRequest(
            Business business, Province province, TaxYear taxYear, TaxYear prior, LocalDate closes) {
        return BusinessHstRequests.ofFiscalYear(business, province, taxYear, prior, closes, market)
                .orElseThrow(() -> new IllegalStateException("Only asked of a business that charges HST"));
    }

    private Province provinceOf(Business business, LocalDate day) {
        return timeline.getPerson(business.getOwnerId()).provinceOn(day);
    }

    private LocalDate closesOf(Business business) {
        LocalDate death = events.getDeath(business.getOwnerId());
        LocalDate cap = death.isBefore(planEnd) ? death : planEnd;
        return business.getBusinessIncome()
                .findEndDate()
                .filter(e -> e.isBefore(cap))
                .orElse(cap);
    }

    private static TaxYear lastCalendarEndingIn(TaxYear threshold) {
        Year endYear = Year.from(threshold.end());
        TaxYear cal = TaxYear.calendar(endYear);
        return cal.end().isAfter(threshold.end()) ? TaxYear.calendar(endYear.minusYears(1)) : cal;
    }

    private Set<PartyId> componentAt(TaxYear period, PartyId party) {
        return componentsByPeriod.computeIfAbsent(period, this::buildComponents).getOrDefault(party, Set.of(party));
    }

    /**
     * Undirected ETA s. 127(1), (2), (4) association components at {@code period.end()}: corporate associations under
     * ITA s. 256 (s. 127(1)), person or associated-group voting control of a corporation (s. 127(2)), and transitive
     * closure (s. 127(4)).
     */
    private Map<PartyId, Set<PartyId>> buildComponents(TaxYear period) {
        LocalDate day = period.end();
        var links = new LinkedHashMap<PartyId, Set<PartyId>>();
        var people = new LinkedHashSet<PersonId>();
        businesses.forEach(b -> people.add(b.getOwnerId()));
        timeline.people().forEach(p -> people.add(p.getId()));
        people.forEach(p -> links.computeIfAbsent(p, _ -> new LinkedHashSet<>()));
        corporations.forEach(c -> links.computeIfAbsent(c.getId(), _ -> new LinkedHashSet<>()));

        // ETA s. 127(1): corporations associated under ITA ss. 256(1)-(6).
        for (var c : corporations) {
            for (var other : associations.associatesAtEndOf(c.getId(), period)) {
                link(links, c.getId(), other);
            }
        }

        // ETA s. 127(2): individual controls a corporation (>50% voting shares directly, via sole-trustee trust, or
        // via a controlled corporation).
        for (var person : people) {
            for (var c : corporations) {
                if (controls(person, c.getId(), day)) {
                    link(links, person, c.getId());
                }
            }
        }

        // ETA s. 127(2) & (4): fixpoint for groups of mutually associated persons controlling a corporation.
        Map<PartyId, Set<PartyId>> components = components(links);
        boolean changed = true;
        while (changed) {
            changed = false;
            var distinctGroups = new LinkedHashSet<>(components.values());
            for (var group : distinctGroups) {
                if (group.size() <= 1) {
                    continue;
                }
                for (var c : corporations) {
                    if (group.contains(c.getId())) {
                        continue;
                    }
                    if (groupControls(group, c.getId(), day)) {
                        link(links, group.iterator().next(), c.getId());
                        changed = true;
                    }
                }
            }
            if (changed) {
                components = components(links);
            }
        }
        return components;
    }

    private boolean controls(PersonId person, CorporationId corporation, LocalDate day) {
        return associations
                .shareholdingsOn(corporation, day)
                .filter(held -> {
                    BigDecimal voting = votingShares(held);
                    return voting.signum() > 0
                            && controlled(person, held, day, Set.of(corporation))
                                            .multiply(BigDecimal.TWO)
                                            .compareTo(voting)
                                    > 0;
                })
                .isPresent();
    }

    private BigDecimal controlled(PersonId person, Shareholdings held, LocalDate day, Set<CorporationId> through) {
        var voting = held.getShareClasses().stream()
                .filter(ShareClass::isVoting)
                .map(ShareClass::getId)
                .collect(Collectors.toSet());
        return held.getShareholders().stream()
                .filter(h -> voting.contains(h.getShareClassId()))
                .filter(h -> holdsFor(person, h.getHolderId(), day, through))
                .map(Shareholding::getShares)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private boolean holdsFor(PersonId person, PartyId holder, LocalDate day, Set<CorporationId> through) {
        return holder.findPerson().filter(person::equals).isPresent()
                || holder.findTrust()
                        .map(trust -> associations.trusteesOn(trust, day))
                        .filter(trustees ->
                                trustees.size() == 1 && trustees.getFirst().equals(person))
                        .isPresent()
                || holder.findCorporation()
                        .filter(c -> !through.contains(c))
                        .flatMap(c -> associations.shareholdingsOn(c, day))
                        .filter(held -> {
                            var path = new HashSet<>(through);
                            path.add(held.getCorporationId());
                            return controlled(person, held, day, path)
                                            .multiply(BigDecimal.TWO)
                                            .compareTo(votingShares(held))
                                    > 0;
                        })
                        .isPresent();
    }

    private boolean groupControls(Set<PartyId> group, CorporationId corporation, LocalDate day) {
        return associations
                .shareholdingsOn(corporation, day)
                .filter(held -> {
                    BigDecimal voting = votingShares(held);
                    if (voting.signum() <= 0) {
                        return false;
                    }
                    var votingClasses = held.getShareClasses().stream()
                            .filter(ShareClass::isVoting)
                            .map(ShareClass::getId)
                            .collect(Collectors.toSet());
                    BigDecimal groupVotes = held.getShareholders().stream()
                            .filter(h -> votingClasses.contains(h.getShareClassId()))
                            .filter(h -> groupHolds(group, h.getHolderId(), day))
                            .map(Shareholding::getShares)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);
                    return groupVotes.multiply(BigDecimal.TWO).compareTo(voting) > 0;
                })
                .isPresent();
    }

    private boolean groupHolds(Set<PartyId> group, PartyId holder, LocalDate day) {
        if (group.contains(holder)) {
            return true;
        }
        return holder.findTrust()
                .map(trust -> associations.trusteesOn(trust, day))
                .filter(trustees -> trustees.size() == 1 && group.contains(trustees.getFirst()))
                .isPresent();
    }

    private static BigDecimal votingShares(Shareholdings held) {
        return held.getShareClasses().stream()
                .filter(ShareClass::isVoting)
                .map(ShareClass::getIssuedShares)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static void link(Map<PartyId, Set<PartyId>> links, PartyId a, PartyId b) {
        if (a.equals(b)) {
            return;
        }
        links.computeIfAbsent(a, _ -> new LinkedHashSet<>()).add(b);
        links.computeIfAbsent(b, _ -> new LinkedHashSet<>()).add(a);
    }

    private static Map<PartyId, Set<PartyId>> components(Map<PartyId, Set<PartyId>> links) {
        var result = new HashMap<PartyId, Set<PartyId>>();
        for (var node : links.keySet()) {
            if (result.containsKey(node)) {
                continue;
            }
            var visited = new LinkedHashSet<PartyId>();
            var queue = new ArrayDeque<PartyId>();
            visited.add(node);
            queue.add(node);
            while (!queue.isEmpty()) {
                var current = queue.poll();
                for (var next : links.getOrDefault(current, Set.of())) {
                    if (visited.add(next)) {
                        queue.add(next);
                    }
                }
            }
            var frozen = Set.copyOf(visited);
            frozen.forEach(member -> result.put(member, frozen));
        }
        return result;
    }
}
