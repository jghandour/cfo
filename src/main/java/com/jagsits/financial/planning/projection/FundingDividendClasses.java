package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.funding.FundingClass;
import com.jagsits.financial.planning.household.funding.FundingClasses;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.projection.trust.TrustPayouts;
import com.jagsits.financial.planning.shareholder.InheritedShares;
import com.jagsits.financial.planning.trust.Trust;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.Year;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The class each taxpayer's funding dividends from a corporation are declared on, by its holders on the day
 * (Shareholders.on: from a rollout's day, the shares it gives): of the classes they hold (a deceased taxpayer's shares
 * their heir's, InheritedShares.holderIn), the one the taxpayers hold the largest share of, so the least is paid
 * outside the household; then the one they hold most of; then the first (docs/model/corporations.md, Conventions).
 * On a redeeming estate freeze, taxpayers' frozen preferred shares ({@link Associations#FROZEN}) are separated from
 * non-frozen classes and trusts'/others' common shares, with {@link Associations#NEW_SHARES} included for new common
 * holders.
 */
final class FundingDividendClasses implements FundingClasses {

    private final Corporation corporation;
    private final Shareholders shareholders;
    private final Set<PersonId> taxpayers;
    private final LifeEvents events;
    private final List<LocalDate> changes;
    private final @Nullable Year redeemingFreezeYear;
    private final Map<PersonId, BigDecimal> frozenOnFreezeDay;
    private final boolean any;
    /** The plan's trusts, by id: what each allocates to whom, for the levelling (FundingClass.allocated). */
    private final Map<TrustId, Trust> trusts;
    /** Whom a trust may pay on a day (TrustPayouts.payable) and who has no return (its dependants). */
    private final DatedPlan plan;

    private final int designatedPersonUnderAge;
    /** Each period's first day (a year's start, a change of holders) → its classes. */
    private final Map<LocalDate, Chosen> byPeriod = new HashMap<>();

    @Builder
    private record Chosen(Map<PersonId, FundingClass> byPerson, List<FundingClass> classes) {
        Chosen {
            byPerson = Maps.copyOf(byPerson);
            classes = List.copyOf(classes);
        }
    }

    private FundingDividendClasses(
            Corporation corporation,
            Shareholders shareholders,
            Set<PersonId> taxpayers,
            DatedPlan plan,
            int designatedPersonUnderAge) {
        this.corporation = corporation;
        this.plan = plan;
        this.designatedPersonUnderAge = designatedPersonUnderAge;
        this.trusts = plan.request().getTrusts().stream().collect(Collectors.toMap(Trust::getId, t -> t));
        this.shareholders = shareholders;
        this.taxpayers = taxpayers;
        this.events = plan.events();
        this.changes = shareholders.changes(corporation);
        LocalDate start = plan.timeline().startDate();
        var freeze = corporation.findFreeze().orElse(null);
        if (freeze != null && corporation.getFreezePayouts().redeemsShares()) {
            this.redeemingFreezeYear = freeze.getYear();
            var freezeDay = freeze.getYear().atDay(1);
            this.frozenOnFreezeDay = freezorsGrowthOnFreezeDay(corporation, shareholders, taxpayers, freezeDay);
            LocalDate postDay = freezeDay.isAfter(start) ? freezeDay : start;
            this.any = !changes.isEmpty()
                    || shared(shareholders.on(corporation, start))
                    || postFreezeNeedsClassSelection(postDay);
        } else {
            this.redeemingFreezeYear = null;
            this.frozenOnFreezeDay = Map.of();
            this.any = !changes.isEmpty() || shared(shareholders.on(corporation, start));
        }
    }

    private static Map<PersonId, BigDecimal> freezorsGrowthOnFreezeDay(
            Corporation corporation, Shareholders shareholders, Set<PersonId> taxpayers, LocalDate freezeDay) {
        var frozen = new LinkedHashMap<PersonId, BigDecimal>();
        for (var holder : shareholders.on(corporation, freezeDay)) {
            var person = holder.getHolderId().findPerson().filter(taxpayers::contains);
            if (person.isEmpty()) {
                continue;
            }
            for (var holding : holder.getHoldings()) {
                if (corporation.isGrowthClass(holding.getShareClassId())) {
                    frozen.merge(person.get(), holding.getShares(), BigDecimal::add);
                }
            }
        }
        return Map.copyOf(frozen);
    }

    private boolean postFreezeNeedsClassSelection(LocalDate postDay) {
        var post = choose(postDay);
        if (post.classes().size() > 1) {
            return true;
        }
        return post.classes().stream()
                .anyMatch(c -> !c.frozen() || c.shared() || !c.others().isEmpty());
    }

    /** The corporation's, or none where each taxpayer holds their classes alone and the holders never change. */
    static FundingClasses of(
            Corporation corporation,
            Shareholders shareholders,
            Set<PersonId> taxpayers,
            DatedPlan plan,
            int designatedPersonUnderAge) {
        var classes = new FundingDividendClasses(corporation, shareholders, taxpayers, plan, designatedPersonUnderAge);
        return classes.any ? classes : FundingClasses.NONE;
    }

    @Override
    public boolean any() {
        return any;
    }

    @Override
    public Optional<FundingClass> of(PersonId personId, LocalDate day) {
        return Optional.ofNullable(chosen(day).byPerson().get(personId));
    }

    @Override
    public List<FundingClass> classes(LocalDate day) {
        return chosen(day).classes();
    }

    @Override
    public List<FundingClass> classesIn(Year year) {
        var classes = new LinkedHashSet<>(chosen(year.atDay(1)).classes());
        for (var change : changes) {
            if (Year.from(change).equals(year)) {
                classes.addAll(chosen(change).classes());
            }
        }
        return List.copyOf(classes);
    }

    private Chosen chosen(LocalDate day) {
        LocalDate from = LocalDate.of(day.getYear(), 1, 1);
        for (var change : changes) {
            if (!change.isAfter(day) && change.isAfter(from)) {
                from = change;
            }
        }
        return byPeriod.computeIfAbsent(from, this::choose);
    }

    /**
     * Each taxpayer's part of the trusts' shares of the class, by the trust's allocation on the day (the beneficiaries
     * it may pay of the corporation's dividends then, TrustPayouts.payable; the plan's dependants as its payouts have
     * them): the levelling's (FundingClass.allocated). A dependant's part and a corporate beneficiary's leave the
     * household.
     */
    private Map<PersonId, BigDecimal> allocated(Map<PartyId, BigDecimal> others, LocalDate day) {
        var allocated = new LinkedHashMap<PersonId, BigDecimal>();
        others.forEach((holder, shares) -> holder.findTrust().map(trusts::get).ifPresent(trust -> {
            var alive = TrustPayouts.payable(trust, corporation.getId(), day, plan, designatedPersonUnderAge);
            var dependants = plan.request().getDependants().stream()
                    .map(Dependant::getId)
                    .toList();
            trust.getAllocation().parts(alive, dependants).forEach((person, part) -> {
                if (taxpayers.contains(person) && part.isPositive()) {
                    allocated.merge(person.requirePerson(), shares.multiply(part.value()), BigDecimal::add);
                }
            });
        }));
        return allocated;
    }

    /** Whether someone else holds some of a class a taxpayer holds. */
    private boolean shared(List<Corporation.Shareholder> holders) {
        var byClass = new HashMap<ShareClassId, Set<PartyId>>();
        var taxpayersClasses = new HashSet<ShareClassId>();
        for (var holder : holders) {
            for (var h : holder.getHoldings()) {
                byClass.computeIfAbsent(h.getShareClassId(), _ -> new HashSet<>())
                        .add(holder.getHolderId());
                if (isTaxpayer(holder.getHolderId())) {
                    taxpayersClasses.add(h.getShareClassId());
                }
            }
        }
        return taxpayersClasses.stream()
                .anyMatch(c -> byClass.getOrDefault(c, Set.of()).size() > 1);
    }

    private boolean isTaxpayer(PartyId party) {
        return party.findPerson().filter(taxpayers::contains).isPresent();
    }

    private Chosen choose(LocalDate from) {
        var year = Year.from(from);
        var holders = shareholders.on(corporation, from);
        boolean frozenActive = redeemingFreezeYear != null && !year.isBefore(redeemingFreezeYear);
        // class → holder → shares, a taxpayer's under whoever holds their shares in the year
        var held = new LinkedHashMap<ShareClassId, Map<PartyId, BigDecimal>>();
        if (frozenActive && !frozenOnFreezeDay.isEmpty()) {
            held.put(Associations.FROZEN, new LinkedHashMap<>());
        }
        for (var holder : holders) {
            PartyId party = partyForFunding(holder.getHolderId(), year);
            BigDecimal toFreeze = frozenActive
                    ? holder.getHolderId()
                            .findPerson()
                            .filter(taxpayers::contains)
                            .map(p -> frozenOnFreezeDay.getOrDefault(p, BigDecimal.ZERO))
                            .orElse(BigDecimal.ZERO)
                    : BigDecimal.ZERO;
            for (var h : holder.getHoldings()) {
                if (toFreeze.signum() > 0 && corporation.isGrowthClass(h.getShareClassId())) {
                    BigDecimal taken = h.getShares().min(toFreeze);
                    toFreeze = toFreeze.subtract(taken);
                    held.computeIfAbsent(Associations.FROZEN, _ -> new LinkedHashMap<>())
                            .merge(party, taken, BigDecimal::add);
                    BigDecimal remaining = h.getShares().subtract(taken);
                    if (remaining.signum() > 0) {
                        held.computeIfAbsent(h.getShareClassId(), _ -> new LinkedHashMap<>())
                                .merge(party, remaining, BigDecimal::add);
                    }
                } else {
                    held.computeIfAbsent(h.getShareClassId(), _ -> new LinkedHashMap<>())
                            .merge(party, h.getShares(), BigDecimal::add);
                }
            }
        }
        if (frozenActive) {
            shareholders
                    .newShares(corporation, from)
                    .forEach((holderId, shares) -> held.computeIfAbsent(
                                    Associations.NEW_SHARES, _ -> new LinkedHashMap<>())
                            .merge(partyForFunding(holderId, year), shares.getShares(), BigDecimal::add));
            var frozenMap = held.get(Associations.FROZEN);
            if (frozenMap != null && frozenMap.isEmpty()) {
                held.remove(Associations.FROZEN);
            }
        }
        var declared = new LinkedHashMap<ShareClassId, FundingClass>();
        for (var entry : held.entrySet()) {
            var ofTaxpayers = new LinkedHashMap<PersonId, BigDecimal>();
            var others = new LinkedHashMap<PartyId, BigDecimal>();
            for (var holder : entry.getValue().entrySet()) {
                if (holder.getValue().signum() <= 0) {
                    continue;
                }
                // A taxpayer no longer alive with no heir in the plan: their part leaves it.
                var taxpayer = holder.getKey()
                        .findPerson()
                        .filter(taxpayers::contains)
                        .filter(person -> events.isAlive(person, year));
                if (taxpayer.isPresent()) {
                    ofTaxpayers.put(taxpayer.get(), holder.getValue());
                } else {
                    others.put(holder.getKey(), holder.getValue());
                }
            }
            if (!ofTaxpayers.isEmpty()) {
                declared.put(
                        entry.getKey(),
                        FundingClass.builder()
                                .shareClassId(entry.getKey())
                                .holders(ofTaxpayers)
                                .others(others)
                                .allocated(allocated(others, from))
                                .frozen(frozenActive && Associations.FROZEN.equals(entry.getKey()))
                                .build());
            }
        }
        var chosen = new LinkedHashMap<PersonId, FundingClass>();
        for (var fundingClass : declared.values()) {
            for (var person : fundingClass.holders().keySet()) {
                chosen.merge(person, fundingClass, (a, b) -> better(a, b, person));
            }
        }
        return Chosen.builder()
                .byPerson(chosen)
                .classes(List.copyOf(new LinkedHashSet<>(chosen.values())))
                .build();
    }

    private PartyId partyForFunding(PartyId holderId, Year year) {
        return holderId.findPerson()
                .filter(taxpayers::contains)
                .<PartyId>map(person -> InheritedShares.holderIn(events, person, year))
                .orElse(holderId);
    }

    /** The one of more taxpayers' share, then of more of the person's shares; the first of two alike. */
    private static FundingClass better(FundingClass first, FundingClass second, PersonId person) {
        Comparator<FundingClass> order = Comparator.<FundingClass, BigDecimal>comparing(
                        c -> Ratio.of(c.taxpayers(), c.issued()).decimal(MathContext.DECIMAL128))
                .thenComparing(c -> c.holders().getOrDefault(person, BigDecimal.ZERO));
        return order.compare(second, first) > 0 ? second : first;
    }
}
