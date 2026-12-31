package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Corporations wound up together in one year, each with the corporations it holds shares of (ITA s. 84(2), 88(1)): a
 * subsidiary's payout doesn't depend on its parent, so each is worked out first, and its parent's wind-up takes the
 * parent's part of it. Where a subsidiary winds up into its parent under s. 88(1) with every share the parent's, it
 * distributes its property to the parent (s. 88(1)(a)) or pays out before the winding-up, the way its route gives; a
 * route not given is the one paying the parent's holders more (docs/model/shares-at-death.md, Conventions): in kind or
 * the way its year gives, or, weighing every way, any s. 88(1) way (sold and distributed on the winding-up where no
 * other corporation of the request holds its shares, paid out before it, in kind), a tie going to the earlier of them; a top parent's s. 88(1) subsidiaries with routes not given,
 * at every level (a subsidiary's own included), take the combination of their ways paying the top parent's holders the
 * most, every combination tried.
 *
 * <p>The years come route-free: a parent's {@code windUp.subsidiaries[]} lists its subsidiaries in the order they are
 * visited, and what depends on the routes (each entry's {@code payoutShare} and {@code propertyDistributed}) is set
 * here. Each group is one request to the corporate tax calculator, which carries its wind-up losses back through
 * {@code precedingYears} (s. 111(1)(b)).
 */
@RequiredArgsConstructor
public final class WindUpGroups {

    private final CorporateTaxCalculator corporateTax;
    private final Year windUpYear;
    private final LawChanges lawChanges;
    /** Every corporation, in the order {@link #distributable()} visits them. */
    private final List<CorporationId> order;
    /** A corporation's year route-free, the same each time asked. */
    private final Function<CorporationId, CorporateTaxYear> years;
    /** The filed years before {@code windUpYear} a loss carries back to, asked when a wind-up is first worked out. */
    private final Supplier<List<CorporateTaxRequest>> precedingYears;
    /** A group's years with each named associated group's members outside the request given on its first. */
    private final Function<Collection<CorporateTaxYear>, List<CorporateTaxYear>> withOutsideAssociates;
    /** Each s. 88(1) subsidiary whose route is given: true where it distributes its property to its parent. */
    private final Map<CorporationId, Boolean> routes;
    /**
     * Whether this is the value's wind-up (s. 70(5)(a)'s hypothetical one, the corporations as they stood): a route not
     * given weighs every s. 88(1) way, its year's {@code distributedOnWindingUp} set for the way tried, rather than in
     * kind against the way its year gives, and every corporation's elections are paid at most what its own deemed
     * dividend leaves ({@link CorporateTaxCalculator#tried}), never refused (docs/model/shares-at-death.md, Conventions).
     */
    private final boolean everyWay;

    private final Map<CorporationId, CorporateTax> done = new HashMap<>();
    private final Set<CorporationId> distributed = new HashSet<>();
    /** Each subsidiary a route not given tried not in kind: whether it's sold and distributed on the winding-up. */
    private final Map<CorporationId, Boolean> onWindingUp = new HashMap<>();
    /** Each s. 88(1) subsidiary's own group wound up, by the ways set below it. */
    private final Map<Below, Wound> belows = new HashMap<>();
    /** Each corporation with its s. 88(1) subsidiaries, theirs following each. */
    private final Map<CorporationId, List<CorporationId>> trees = new HashMap<>();
    /** Each top parent's s. 88(1) subsidiaries whose route isn't given. */
    private final Map<CorporationId, List<CorporationId>> opens = new HashMap<>();

    private @Nullable Map<CorporationId, CorporationId> parents;

    private TablesUsed tables = TablesUsed.NONE;

    /** The tables every wind-up worked so far read, preceding years' included. */
    public TablesUsed tables() {
        return tables;
    }

    /** The corporation's wind-up, as worked out with its subsidiaries. */
    public WindUpPaidOut windUp(CorporationId id) {
        return tax(id).getWindUp();
    }

    /** The subsidiaries that could distribute their property to their parent, in the order of {@code order}. */
    public List<CorporationId> distributable() {
        return order.stream()
                .flatMap(parent -> distributable(parent).stream())
                .distinct()
                .toList();
    }

    /** Whether the subsidiary's property is distributed to its parent in the wind-up. */
    public boolean distributes(CorporationId subsidiary) {
        order.forEach(this::tax);
        return distributed.contains(subsidiary);
    }

    /**
     * The corporation's group route-free years with the routes written (each subsidiary entry's {@code
     * payoutShare} and {@code propertyDistributed}), each subsidiary before its parent, before any carry-back: what a
     * caller files with the preceding years, so corporate tax carries each wind-up's loss back itself.
     */
    public Map<CorporationId, CorporateTaxYear> routed(CorporationId id) {
        tax(id);
        return group(id);
    }

    private CorporateTax tax(CorporationId id) {
        var known = done.get(id);
        if (known != null) {
            return known;
        }
        var parent = parents().get(id);
        if (parent != null) {
            // Wound up into its parent under s. 88(1): its subsidiaries' ways are settled with its top parent's.
            tax(parent);
            return getRequired(done, id);
        }
        var tree = tree(id);
        // What it and its s. 88(1) subsidiaries hold shares of otherwise, each wound up first.
        for (var member : tree) {
            for (var subsidiary : subsidiaries(member)) {
                if (!tree.contains(subsidiary)) {
                    tax(subsidiary);
                }
            }
        }
        for (var member : tree) {
            for (var subsidiary : routesSet(member)) {
                if (Boolean.TRUE.equals(routes.get(subsidiary))) {
                    distributed.add(subsidiary);
                }
            }
        }
        var open = open(id);
        var wound = open.isEmpty() ? woundUp(id) : mostToHolders(id, open);
        // Each s. 88(1) subsidiary's own wind-up with the ways chosen, each before its parent.
        for (var member : tree.reversed()) {
            if (!member.equals(id)) {
                finish(member, below(member));
            }
        }
        return finish(id, wound);
    }

    private CorporateTax finish(CorporationId id, Wound wound) {
        var tax = getRequired(wound.taxes(), id);
        tables = tables.plus(tax.tables()).plus(wound.tables());
        done.put(id, tax);
        return tax;
    }

    /**
     * The top parent's group wound up with the open ways of every s. 88(1) subsidiary in it, at every level, the
     * combination paying the top parent's holders the most: every combination tried, since one subsidiary's way can
     * change what another's is worth to the top parent (a loss one distributes netting a gain another does, s. 3(b)),
     * a subsidiary's own subsidiaries' ways included (property distributed to it passed on at its cost amount if it
     * distributes its own, s. 88(1)(a), (c)), each subsidiary's ways in the order a tie goes and the first listed (the
     * top parent's subsidiaries, then each one's own, in turn) deciding first, the ways left set to the combination
     * chosen.
     */
    private Wound mostToHolders(CorporationId parent, List<CorporationId> open) {
        var ways = open.stream()
                .map(subsidiary -> ways(subsidiary, getRequired(parents(), subsidiary)))
                .toList();
        var tried = new int[open.size()];
        List<Way> chosen = null;
        Wound most = null;
        do {
            var combination = new ArrayList<Way>(open.size());
            for (int i = 0; i < open.size(); i++) {
                var way = ways.get(i).get(tried[i]);
                combination.add(way);
                set(open.get(i), way);
            }
            var wound = woundUp(parent);
            if (most == null
                    || paidOut(wound, parent).minus(paidOut(most, parent)).isPositive()) {
                chosen = combination;
                most = wound;
            }
        } while (next(tried, ways));
        for (int i = 0; i < open.size(); i++) {
            set(open.get(i), requireNonNull(chosen).get(i));
        }
        return requireNonNull(most);
    }

    /**
     * An s. 88(1) subsidiary's own group wound up with the ways now set below it, each set of them worked once: what
     * its parent's wind-up reads of it doesn't depend on the parent.
     */
    private Wound below(CorporationId subsidiary) {
        var key = Below.builder()
                .subsidiary(subsidiary)
                .ways(tree(subsidiary).stream().skip(1).map(this::way).toList())
                .build();
        var known = belows.get(key);
        if (known != null) {
            return known;
        }
        var wound = woundUp(subsidiary);
        belows.put(key, wound);
        return wound;
    }

    /** An s. 88(1) subsidiary with the ways set below it, its own and its subsidiaries' in turn. */
    @Builder
    private record Below(CorporationId subsidiary, List<Way> ways) {

        Below {
            requireNonNull(subsidiary);
            ways = List.copyOf(ways);
        }
    }

    /** The corporation's wind-up as it stands: settled, or an s. 88(1) subsidiary's with the ways now set below it. */
    private WindUpPaidOut current(CorporationId id) {
        var known = done.get(id);
        return (known != null ? known : getRequired(below(id).taxes(), id)).getWindUp();
    }

    /** Each s. 88(1) subsidiary's parent. */
    private Map<CorporationId, CorporationId> parents() {
        if (parents == null) {
            var found = new HashMap<CorporationId, CorporationId>();
            order.forEach(parent -> woundUpInto(parent).forEach(subsidiary -> found.put(subsidiary, parent)));
            parents = found;
        }
        return parents;
    }

    /** The s. 88(1) subsidiaries a route is set for under {@code member}: every one weighing every way, else in kind's. */
    private List<CorporationId> routesSet(CorporationId member) {
        return everyWay ? woundUpInto(member) : distributable(member);
    }

    /** The s. 88(1) subsidiaries in the top parent's tree, at every level, whose route isn't given: those tried. */
    private List<CorporationId> open(CorporationId top) {
        var known = opens.get(top);
        if (known != null) {
            return known;
        }
        var open = new ArrayList<CorporationId>();
        for (var member : tree(top)) {
            for (var subsidiary : routesSet(member)) {
                if (!routes.containsKey(subsidiary)) {
                    open.add(subsidiary);
                }
            }
        }
        var built = List.copyOf(open);
        opens.put(top, built);
        return built;
    }

    /**
     * The corporations whose deemed dividend the ways tried reach: each subsidiary whose way is tried, and every
     * corporation it winds up into under s. 88(1), up to the top parent, each taking what its subsidiary pays out. A
     * route given that none of them winds up into pays out the same whatever is tried (a subsidiary's payout doesn't
     * depend on its parent), so its split is the one filed.
     */
    private Set<CorporationId> reached(List<CorporationId> open) {
        var reached = new HashSet<CorporationId>();
        for (var subsidiary : open) {
            @Nullable CorporationId at = subsidiary;
            while (at != null) {
                reached.add(at);
                at = parents().get(at);
            }
        }
        return reached;
    }

    /** The top parent of the corporation's tree: itself where it winds up into no parent under s. 88(1). */
    private CorporationId top(CorporationId id) {
        var top = id;
        for (var parent = parents().get(top); parent != null; parent = parents().get(top)) {
            top = parent;
        }
        return top;
    }

    /** The corporation, then each of its s. 88(1) subsidiaries followed by its own, in turn. */
    private List<CorporationId> tree(CorporationId top) {
        var known = trees.get(top);
        if (known != null) {
            return known;
        }
        var tree = new ArrayList<CorporationId>();
        tree.add(top);
        woundUpInto(top).forEach(subsidiary -> tree.addAll(tree(subsidiary)));
        var built = List.copyOf(tree);
        trees.put(top, built);
        return built;
    }

    /** The next combination after {@code tried}, the last subsidiary's way turning fastest; false past the last. */
    private static boolean next(int[] tried, List<List<Way>> ways) {
        for (int i = tried.length - 1; i >= 0; i--) {
            if (++tried[i] < ways.get(i).size()) {
                return true;
            }
            tried[i] = 0;
        }
        return false;
    }

    /** An s. 88(1) way out of a subsidiary into its parent. */
    private enum Way {
        /** It sells its property and distributes what it has on the winding-up. */
        ON_WINDING_UP,
        /** It sells its property and pays out its paid-up capital and dividends before the winding-up. */
        BEFORE_WINDING_UP,
        /** It distributes its property to its parent (s. 88(1)(a)). */
        IN_KIND
    }

    /**
     * The ways a route not given tries, in the order a tie goes: every s. 88(1) way (on the winding-up only where no
     * other corporation of the request holds its shares, in kind only where it's distributable), else the way its year
     * gives and in kind.
     */
    private List<Way> ways(CorporationId subsidiary, CorporationId parent) {
        var ways = new ArrayList<Way>();
        if (everyWay) {
            if (heldInTheRequestOnlyBy(subsidiary, parent)) {
                ways.add(Way.ON_WINDING_UP);
            }
            ways.add(Way.BEFORE_WINDING_UP);
        } else {
            ways.add(yearsWay(subsidiary));
        }
        if (distributable(parent).contains(subsidiary)) {
            ways.add(Way.IN_KIND);
        }
        return ways;
    }

    /**
     * Whether no corporation of the request but its parent holds the subsidiary's shares: distributing all it has on
     * the winding-up, it pays another holder too, which corporate tax doesn't model (ParentsOfTheWindUps refuses it).
     */
    private boolean heldInTheRequestOnlyBy(CorporationId subsidiary, CorporationId parent) {
        return order.stream()
                .filter(holder -> !holder.equals(parent))
                .noneMatch(holder -> subsidiaries(holder).contains(subsidiary));
    }

    /** The subsidiary's way as now set. */
    private Way way(CorporationId subsidiary) {
        if (distributed.contains(subsidiary)) {
            return Way.IN_KIND;
        }
        var sold = onWindingUp.get(subsidiary);
        if (sold == null) {
            return yearsWay(subsidiary);
        }
        return sold ? Way.ON_WINDING_UP : Way.BEFORE_WINDING_UP;
    }

    private Way yearsWay(CorporationId subsidiary) {
        return years.apply(subsidiary).getWindUp().isDistributedOnWindingUp()
                ? Way.ON_WINDING_UP
                : Way.BEFORE_WINDING_UP;
    }

    private void set(CorporationId subsidiary, Way way) {
        if (way == Way.IN_KIND) {
            distributed.add(subsidiary);
            onWindingUp.remove(subsidiary);
        } else {
            distributed.remove(subsidiary);
            onWindingUp.put(subsidiary, way == Way.ON_WINDING_UP);
        }
    }

    private Map<CorporationId, CorporateTaxYear> group(CorporationId id) {
        var group = new LinkedHashMap<CorporationId, CorporateTaxYear>();
        addWithSubsidiaries(id, group);
        return group;
    }

    private void addWithSubsidiaries(CorporationId id, Map<CorporationId, CorporateTaxYear> group) {
        if (group.containsKey(id)) {
            return;
        }
        var year = years.apply(id);
        var subsidiaries = new ArrayList<Subsidiary>();
        for (var entry : year.getWindUp().getSubsidiaries()) {
            var subsidiary = entry.getCorporationId();
            addWithSubsidiaries(subsidiary, group);
            boolean propertyDistributed = distributed.contains(subsidiary);
            // Paid out, a parent its wind-up lists by class takes its classes' part: no payout share.
            boolean listed = years.apply(subsidiary).getWindUp().listsByClass(id);
            var routed = (propertyDistributed
                            ? entry.withExactPayoutShare(Ratio.ONE)
                            : listed
                                    ? entry.toBuilder()
                                            .payoutShare(null)
                                            .shares(null)
                                            .issuedShares(null)
                                            .build()
                                    : entry.withExactPayoutShare(payoutShare(subsidiary, id)))
                    .toBuilder().propertyDistributed(propertyDistributed);
            // s. 88(1)(d) bumps only property distributed to the parent: a route tried here that pays out before the
            // winding-up has nothing for the designation to bump, so it goes with the route; a route given keeps it,
            // for corporate tax to refuse.
            if (!propertyDistributed && !routes.containsKey(subsidiary)) {
                routed.bumpDesignated(null);
            }
            // Its property distributed (s. 88(1)(a)), it doesn't distribute what it sold it for: the year's
            // distributedOnWindingUp is its way out not in kind, so a route tried here in kind drops it; a route given
            // keeps it, for corporate tax to refuse.
            if (propertyDistributed && !routes.containsKey(subsidiary)) {
                group.computeIfPresent(
                        subsidiary, (_, y) -> y.withWindUp(y.getWindUp().withDistributedOnWindingUp(false)));
            }
            // A route tried not in kind is sold and distributed on the winding-up or paid out before it, as tried.
            var sold = onWindingUp.get(subsidiary);
            if (!propertyDistributed && sold != null && !routes.containsKey(subsidiary)) {
                boolean onIt = sold;
                group.computeIfPresent(
                        subsidiary, (_, y) -> y.withWindUp(y.getWindUp().withDistributedOnWindingUp(onIt)));
            }
            subsidiaries.add(routed.build());
        }
        group.put(id, year.withWindUp(year.getWindUp().withSubsidiaries(subsidiaries)));
    }

    /** The parent's part of what the subsidiary pays out, by its shares of each class (s. 84(2)). */
    private Ratio payoutShare(CorporationId subsidiary, CorporationId parent) {
        var windUp = current(subsidiary);
        Money paidOut = windUp.fundsDistributed();
        if (!paidOut.isPositive()) {
            return Ratio.ZERO;
        }
        Money part = windUp.shareClasses().stream()
                .flatMap(k -> k.shareholders().stream())
                .filter(holder -> holder.holderId().equals(parent))
                .map(WindUpPaidOut.ShareClass.Holder::fundsDistributed)
                .collect(Money.summing());
        return Ratio.of(part, paidOut);
    }

    /**
     * Its subsidiaries that could distribute their property to it on the winding-up (s. 88(1)(a), (c)): those winding
     * up into it under s. 88(1) with every issued share its (a distribution to other shareholders isn't modelled),
     * whether or not they'd pay anything out: s. 88(1)(a) passes "each property ... distributed to the parent on the
     * winding-up" at its cost amount, money or not, so property worth less than its cost passes its cost to the parent
     * (s. 88(1)(c)) where a sale would leave the loss in the subsidiary.
     */
    private List<CorporationId> distributable(CorporationId parent) {
        return subsidiaries(parent).stream()
                .filter(subsidiary -> years.apply(subsidiary).getWindUp().heldWhollyBy(parent))
                .filter(subsidiary -> years.apply(subsidiary)
                        .getWindUp()
                        .parent()
                        .filter(parent::equals)
                        .isPresent())
                .toList();
    }

    /** Its subsidiaries winding up into it under s. 88(1), as their shares give their parent. */
    private List<CorporationId> woundUpInto(CorporationId parent) {
        return subsidiaries(parent).stream()
                .filter(subsidiary -> years.apply(subsidiary)
                        .getWindUp()
                        .parent()
                        .filter(parent::equals)
                        .isPresent())
                .toList();
    }

    private List<CorporationId> subsidiaries(CorporationId parent) {
        return years.apply(parent).getWindUp().getSubsidiaries().stream()
                .map(Subsidiary::getCorporationId)
                .toList();
    }

    private static Money paidOut(Wound wound, CorporationId id) {
        return getRequired(wound.taxes(), id).getWindUp().fundsDistributed();
    }

    /** A group's tax, and the tables its wind-up read, preceding years' included. */
    @Builder(toBuilder = true)
    private record Wound(Map<CorporationId, CorporateTax> taxes, TablesUsed tables) {

        Wound {
            taxes = Maps.copyOf(taxes);
            requireNonNull(tables);
        }
    }

    /**
     * The corporation's group wound up, passing up to three filed preceding years so the corporate tax calculator
     * carries each corporation's wind-up net capital loss back (s. 111(1)(b)), reassesses those years, and applies the
     * resulting refunds, RDTOH changes, and Schedule 53 Part 2 adjustments in one call. The value's wind-up ({@link
     * #everyWay}) pays every corporation's split given at most what its own deemed dividend leaves ({@link
     * CorporateTaxCalculator#tried}). Otherwise, where its tree has a route not given, the ways set are tried ones, not
     * the request's: the split given of each corporation they reach ({@link #reached}) is paid at most what the deemed
     * dividend of the way tried leaves, the request's being for the route it files; every other's, a route given
     * elsewhere in the tree among them, is refused past its own as filed (docs/model/shares-at-death.md,
     * Conventions).
     */
    private Wound woundUp(CorporationId id) {
        var request = CorporateTaxRequest.builder()
                .year(windUpYear)
                .corporations(withOutsideAssociates.apply(group(id).values()))
                .precedingYears(precedingYears.get())
                .lawChanges(lawChanges)
                .build();
        var open = open(top(id));
        // The value's wind-up (everyWay) is the corporations as they stood, not the one the elections were made on:
        // each takes its elections at most what its own deemed dividend leaves, rather than refused past it. It reads
        // them at all because what the wind-up pays the holders, so the shares' value, turns on them (the capital
        // dividend's part and Part III tax past the account), and the request gives the estate's, the planner's choice.
        var response = everyWay
                ? corporateTax.tried(request, group(id).keySet())
                : open.isEmpty() ? corporateTax.calculate(request) : corporateTax.tried(request, reached(open));
        return Wound.builder()
                .taxes(response.corporations())
                .tables(TablesUsed.of(response.engine().tables()))
                .build();
    }
}
