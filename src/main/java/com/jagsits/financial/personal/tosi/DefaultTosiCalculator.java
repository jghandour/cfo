package com.jagsits.financial.personal.tosi;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableList;
import static java.util.stream.Collectors.toCollection;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.personal.tosi.TosiResponse.Exclusion;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Each dividend is an excluded amount if the individual's own facts make it one (s. 120.4(1) "excluded amount" (e),
 * (g)), else if it would be one for their spouse aged 64 or more before the year ((1.1)(c)(i)) or for the spouse who
 * died, in their last year ((1.1)(c)(ii)); the rest is split income. Shares inherited carry the deceased's five years
 * in the business and age ((1.1)(b)(ii), (iii)).
 */
@RequiredArgsConstructor
class DefaultTosiCalculator implements TosiCalculator {

    private final Undated<PrescribedRates> rates;
    private final TosiRules rules;
    /** The TOSI rules' table, read for every request. */
    private final TablesUsed rulesUsed;

    private final String engineVersion;

    @Override
    public TablesUsed tablesUsed(Year year) {
        return rates.used().plus(rulesUsed);
    }

    /**
     * Wholly excluded dividends first; then, on what is still split income, the returns "to the extent" each excludes
     * ("reasonable return" (a): of an amount that would be split income), the individual's own, the spouse's of 64 or
     * more and the deceased spouse's. The law sets each return's amount, not the dividends it goes to, so they're set
     * for the most excluded ({@link ReturnsAllocation}): each corporation's reasonable returns on its dividends they
     * reach (an heir's deemed age reaches only the inherited shares' dividends), each person's safe harbour capital
     * return, one for their year whichever corporation pays, on any.
     */
    @Override
    public TosiResponse calculate(TosiRequest request) {
        if (!specifiedIndividual(request.getIndividual(), request.getYear())) {
            return noSplitIncome(request);
        }
        var dividends = request.getDividends();
        var worked = work(request, deathRule(request), inOrderReceived(dividends));
        var left = worked.left();
        var exclusions = worked.exclusions();
        var answered = new ArrayList<TosiResponse.Dividend>();
        Money split = Money.ZERO;
        for (int i = 0; i < dividends.size(); i++) {
            Money amount = dividends.get(i).getTaxableAmount();
            // Each dividend's excluded amount at the cent, the split income T1206's total of what's left of them; a
            // dividend excluded only where an exclusion applies, so not one of nil none reaches.
            Money excluded = amount.toWorking().minus(left.get(i)).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money splitPart = amount.minus(excluded);
            answered.add(TosiResponse.Dividend.builder()
                    .corporationId(dividends.get(i).getCorporationId())
                    .taxableAmount(amount)
                    .excluded(exclusions.get(i) != null && !splitPart.isPositive())
                    .excludedAmount(excluded)
                    .exclusion(exclusions.get(i))
                    .build());
            split = split.plus(splitPart);
        }
        return TosiResponse.builder()
                .engine(Engine.of(engineVersion, rates.used().plus(rulesUsed)))
                .year(request.getYear())
                .specifiedIndividual(true)
                .dividends(answered)
                .splitIncome(split)
                .build();
    }

    /**
     * What's left of each dividend as split income after the exclusions, and the first exclusion of each: the wholly
     * excluded parts first, then the returns. With the death rule (s. 120.4(1.1)(b)) as it applies, the individual
     * engaged in the businesses it deems ((ii)) and of 24 for paragraph (g) on the inherited property it applies to
     * ((iii)); with {@link DeathRule#NONE}, as "if this section were read without reference to this paragraph".
     */
    private Worked work(TosiRequest request, DeathRule deathRule, List<Integer> order) {
        var dividends = request.getDividends();
        var left = new ArrayList<WorkingMoney>();
        var exclusions = new ArrayList<@Nullable Exclusion>();
        for (var dividend : dividends) {
            WorkingMoney split = WorkingMoney.ZERO;
            Exclusion first = null;
            for (var part : parts(dividend)) {
                var whole = exclusion(request, dividend, part.businesses(), deathRule);
                if (whole.isPresent()) {
                    first = earlier(first, whole.get());
                } else {
                    split = split.plus(part.amount());
                }
            }
            left.add(split);
            exclusions.add(first);
        }
        var sources = returns(request, deathRule).stream()
                .flatMap(theirs -> theirs.sources(dividends).stream())
                .toList();
        if (sources.isEmpty()) {
            return Worked.builder().left(left).exclusions(exclusions).build();
        }
        var allocated = ReturnsAllocation.allocate(sources, left, order);
        for (int i = 0; i < dividends.size(); i++) {
            left.set(i, left.get(i).minus(allocated.excluded().get(i)));
            var exclusion = allocated.exclusions().get(i);
            if (exclusion != null) {
                exclusions.set(i, earlier(exclusions.get(i), exclusion));
            }
        }
        return Worked.builder().left(left).exclusions(exclusions).build();
    }

    /**
     * The order the returns are set on the dividends in (each taking the most they can exclude of it, those before it
     * keeping theirs): by the day received (any day first), then the payer, then the amount, then the rest of its facts,
     * so the request's order of the dividends decides nothing.
     */
    private static List<Integer> inOrderReceived(List<TosiRequest.Dividend> dividends) {
        int size = dividends.size();
        if (size == 1) {
            return List.of(0);
        }
        Comparator<Integer> received = Comparator.comparing(
                (Integer i) -> dividends.get(i).findReceivedOn().orElse(LocalDate.MIN));
        return IntStream.range(0, size)
                .boxed()
                .sorted(received.thenComparing(
                                i -> dividends.get(i).getCorporationId().value())
                        .thenComparing(i -> dividends.get(i).getTaxableAmount())
                        .thenComparing(i -> dividends.get(i).toString()))
                .toList();
    }

    @Builder
    private record Worked(List<WorkingMoney> left, List<@Nullable Exclusion> exclusions) {

        Worked {
            left = List.copyOf(left);
            exclusions = unmodifiableList(new ArrayList<>(exclusions));
        }
    }

    /**
     * What s. 120.4(1.1)(b) reaches: it applies "if an amount would — if this section were read without reference to
     * this paragraph — be split income of a specified individual who has attained the age of 17 years before the year
     * in respect of a property" acquired as a consequence of a death; then (iii) deems the individual of 24 for
     * paragraph (g) "in respect of that property" ({@code properties}), and (ii) engaged "throughout those five years"
     * in each business the deceased was engaged in throughout five previous taxation years, for the definition
     * "excluded business" and so for every amount of theirs derived from one ({@code deemedEngaged}).
     */
    @Builder
    private record DeathRule(Set<Inherited> properties, Set<CorporationId> deemedEngaged) {

        DeathRule {
            properties = Set.copyOf(properties);
            deemedEngaged = Set.copyOf(deemedEngaged);
        }

        /** The section read without the paragraph. */
        static final DeathRule NONE =
                DeathRule.builder().properties(Set.of()).deemedEngaged(Set.of()).build();

        /** The deceased whose age (iii) gives the individual on the dividend's property, where (b) applies to it. */
        TosiRequest.@Nullable Individual deemedAgeFrom(TosiRequest.Dividend dividend) {
            return Inherited.of(dividend)
                    .filter(properties::contains)
                    .map(Inherited::from)
                    .orElse(null);
        }
    }

    /** A property acquired as a consequence of a death: the payer's shares inherited from the deceased. */
    @Builder
    private record Inherited(CorporationId corporationId, TosiRequest.Individual from) {

        static Optional<Inherited> of(TosiRequest.Dividend dividend) {
            return dividend.findInheritedFrom()
                    .map(from -> Inherited.builder()
                            .corporationId(dividend.getCorporationId())
                            .from(from)
                            .build());
        }
    }

    /**
     * The inherited properties (1.1)(b) applies to, and the businesses it deems the individual engaged in: each
     * property some of whose amounts would be split income without the paragraph, the year's dividends worked with the
     * section's other exclusions and the returns set on the property's amounts last. The request gives each return's
     * amount, not the amounts it's on, and sets them for the most excluded: the returns on the other dividends first
     * (those not on inherited property, then the other inherited properties'), so an inherited amount they can't all
     * cover is split income without the paragraph and (b) applies; each property tested last, the order the dividends
     * are given in doesn't decide it.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1.1)(b)", name = "Property acquired on a death")
    private DeathRule deathRule(TosiRequest request) {
        Year year = request.getYear();
        if (!attainedBefore(request.getIndividual(), rules.getAdultAge(), year)) {
            return DeathRule.NONE;
        }
        var dividends = request.getDividends();
        LinkedHashSet<Inherited> inherited = null;
        for (int i = 0; i < dividends.size(); i++) {
            var opt = Inherited.of(dividends.get(i));
            if (opt.isPresent()) {
                if (inherited == null) {
                    inherited = new LinkedHashSet<>();
                }
                inherited.add(opt.get());
            }
        }
        if (inherited == null) {
            return DeathRule.NONE;
        }
        var properties = new LinkedHashSet<Inherited>();
        var deemed = new HashSet<CorporationId>();
        for (var property : inherited) {
            Predicate<Integer> onProperty =
                    i -> Inherited.of(dividends.get(i)).filter(property::equals).isPresent();
            var order = inOrderReceived(dividends).stream()
                    .sorted(Comparator.comparing(onProperty::test))
                    .toList();
            var left = work(request, DeathRule.NONE, order).left();
            boolean splitIncome = IntStream.range(0, dividends.size()).anyMatch(i -> {
                if (!onProperty.test(i)) {
                    return false;
                }
                Money amount = dividends.get(i).getTaxableAmount();
                Money excluded = amount.toWorking().minus(left.get(i)).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                return amount.minus(excluded).isPositive();
            });
            if (splitIncome) {
                properties.add(property);
                property.from().getHoldings().stream()
                        .map(TosiRequest.Holding::getCorporationId)
                        .filter(business -> engagedFiveYears(property.from(), business, year))
                        .forEach(deemed::add);
            }
        }
        return DeathRule.builder().properties(properties).deemedEngaged(deemed).build();
    }

    /**
     * "specified individual": resident in Canada at the end of the year (or immediately before a death in it) and,
     * not 17 before the year, with a parent resident in Canada at any time in it.
     */
    private boolean specifiedIndividual(TosiRequest.Individual individual, Year year) {
        return !individual.isNotResidentInCanada()
                && (attainedBefore(individual, rules.getAdultAge(), year) || !individual.isNoParentResidentInCanada());
    }

    /** Not a specified individual: none of the dividends is split income, nor an excluded amount. */
    private TosiResponse noSplitIncome(TosiRequest request) {
        return TosiResponse.builder()
                .engine(Engine.of(engineVersion, rates.used().plus(rulesUsed)))
                .year(request.getYear())
                .specifiedIndividual(false)
                .dividends(request.getDividends().stream()
                        .map(d -> TosiResponse.Dividend.builder()
                                .corporationId(d.getCorporationId())
                                .taxableAmount(d.getTaxableAmount())
                                .excluded(false)
                                .excludedAmount(Money.ZERO)
                                .build())
                        .toList())
                .splitIncome(Money.ZERO)
                .build();
    }

    /**
     * The individual's returns, then each spouse's whose facts (1.1)(c) reads, as {@link #spouses} gives them: one
     * person's once for their year, however many of (1.1)(c)'s paragraphs and unions reach them (a spouse of 64 dying in
     * the year: (c)(i) and (c)(ii) both put the amount in their income for that one year; a spouse again after a gap,
     * given once for each union), on the amounts any of those reaches.
     */
    private List<Returns> returns(TosiRequest request, DeathRule deathRule) {
        var returns = new ArrayList<Returns>();
        returns.add(new Returns(request, request.getIndividual(), request.getYear(), List.of(), deathRule));
        var byPerson = new LinkedHashMap<Map.Entry<PersonId, Year>, List<Spouse>>();
        spouses(request)
                .forEach(s -> byPerson.computeIfAbsent(
                                Map.entry(s.individual().getId(), s.year()), _ -> new ArrayList<>())
                        .add(s));
        byPerson.values().forEach(views -> {
            var first = views.getFirst();
            returns.add(new Returns(first.asOf(), first.individual(), first.year(), views, DeathRule.NONE));
        });
        return returns;
    }

    /**
     * A spouse or common-law partner whose facts (1.1)(c) reads: the request as their year has it, the exclusion it's
     * reported under, and the amounts it reaches.
     */
    @Builder
    private record Spouse(
            TosiRequest.Individual individual,
            TosiRequest asOf,
            Year year,
            Exclusion as,
            Predicate<TosiRequest.Dividend> reaches) {}

    /**
     * The spouses (1.1)(c) reads, in its order: (i) a spouse or common-law partner who "has attained the age of 64 years
     * before the year", for the year, on an amount received while the union holds (the provision names no other time);
     * (ii) one "who was, immediately before their death, the specified individual's spouse", for "their last taxation
     * year", on every amount: a spouse dying in the year whose union held at the death, whose last year it is (s.
     * 249(1)(c)), and the deceased spouse given, as of theirs.
     */
    private List<Spouse> spouses(TosiRequest request) {
        var mainSpouse = request.findSpouse();
        var others = request.getOtherSpouses();
        var deceased = request.findDeceasedSpouse();
        Year year = request.getYear();
        var inTheYear = new ArrayList<TosiRequest.Individual>(1 + others.size());
        mainSpouse.ifPresent(inTheYear::add);
        inTheYear.addAll(others);
        if (inTheYear.isEmpty() && deceased.isEmpty()) {
            return List.of();
        }
        var spouses = new ArrayList<Spouse>(2);
        for (int i = 0; i < inTheYear.size(); i++) {
            var s = inTheYear.get(i);
            if (attainedBefore(s, rules.getSpouseAge(), year)) {
                spouses.add(Spouse.builder()
                        .individual(s)
                        .asOf(request)
                        .year(year)
                        .as(Exclusion.SPOUSE_AGED_64)
                        .reaches(d -> d.findReceivedOn().map(s::unionHoldsOn).orElse(true))
                        .build());
            }
        }
        for (int i = 0; i < inTheYear.size(); i++) {
            var s = inTheYear.get(i);
            var deathOpt = s.findDeathDate();
            if (deathOpt.isPresent()) {
                var death = deathOpt.get();
                if (Year.from(death).equals(year) && s.unionHeldAtDeath(death)) {
                    spouses.add(Spouse.builder()
                            .individual(s)
                            .asOf(request)
                            .year(year)
                            .as(Exclusion.DECEASED_SPOUSE)
                            .reaches(_ -> true)
                            .build());
                }
            }
        }
        deceased.ifPresent(d -> spouses.add(Spouse.builder()
                .individual(d)
                .asOf(asOfLastYear(request, d))
                .year(lastYear(d, year))
                .as(Exclusion.DECEASED_SPOUSE)
                .reaches(_ -> true)
                .build()));
        return spouses;
    }

    /**
     * The request as the deceased spouse's last year has it ((1.1)(c)(ii)): the corporations' facts in that year where
     * they're given, else the year's.
     */
    private TosiRequest asOfLastYear(TosiRequest request, TosiRequest.Individual deceased) {
        if (request.getDeceasedSpouseCorporations().isEmpty()) {
            return request;
        }
        return request.withYear(lastYear(deceased, request.getYear()))
                .withCorporations(request.getDeceasedSpouseCorporations());
    }

    private @Nullable Exclusion earlier(@Nullable Exclusion a, Exclusion b) {
        return a == null || b.compareTo(a) < 0 ? b : a;
    }

    /** The part of a dividend a person's returns take, and the exclusion it is reported under. */
    @Builder
    private record Taken(WorkingMoney amount, Exclusion exclusion) {}

    /**
     * One person's returns in their year, what's left of each: from 17 to 24 before it, the safe harbour capital return
     * ((f)(i): the year's highest prescribed rate times each contribution in support of any related business, by its
     * days over the year's, one amount for the year) and a reasonable return on arm's length capital
     * ((f)(ii)); from 24, or deemed so for inherited property ((1.1)(b)(iii)), a reasonable return ((g)(ii)). The
     * spouse's and the deceased spouse's are named for them ({@code as}).
     */
    private final class Returns {
        private final TosiRequest request;
        private final TosiRequest.Individual individual;
        private final Year year;
        /**
         * A spouse's: the ways (1.1)(c) reads them, each with the amounts it reaches and the exclusion it's reported
         * under; none: the individual's own, on every amount.
         */
        private final List<Spouse> views;
        /** (1.1)(b) as it applies: the individual's deemed age on the inherited property it reaches ((iii)). */
        private final DeathRule deathRule;

        Returns(
                TosiRequest request,
                TosiRequest.Individual individual,
                Year year,
                List<Spouse> views,
                DeathRule deathRule) {
            this.request = request;
            this.individual = individual;
            this.year = year;
            this.views = views;
            this.deathRule = deathRule;
        }

        /** Their returns reach the dividend: the individual's every one, a spouse's those any of their views reaches. */
        private boolean reaches(TosiRequest.Dividend dividend) {
            return views.isEmpty()
                    || views.stream().anyMatch(view -> view.reaches().test(dividend));
        }

        /**
         * The exclusion a return of theirs of this kind is reported under on a dividend it reaches: a spouse's, the first
         * of the views reaching it.
         */
        private Exclusion as(TosiRequest.Dividend dividend, Exclusion kind) {
            return views.stream()
                    .filter(view -> view.reaches().test(dividend))
                    .map(Spouse::as)
                    .min(Comparator.naturalOrder())
                    .orElse(kind);
        }

        /**
         * Their returns as amounts to set, each with the dividends (by index) it reaches: each corporation's reasonable
         * returns of each paragraph on its dividends they reach, and from 17 to 24 the safe harbour capital return, one
         * for the year, on every dividend they reach.
         */
        List<ReturnsAllocation.Source> sources(List<TosiRequest.Dividend> dividends) {
            boolean isYoung = young(individual, year);
            boolean anyReasonable = false;
            var holdings = individual.getHoldings();
            for (int i = 0; i < holdings.size(); i++) {
                var h = holdings.get(i);
                if (h.findReasonableReturn().isPresent()
                        || (isYoung
                                && h.findReasonableReturnOnArmsLengthCapital().isPresent())) {
                    anyReasonable = true;
                    break;
                }
            }
            if (!isYoung && !anyReasonable) {
                return List.of();
            }
            var reasonable = new LinkedHashMap<Map.Entry<Exclusion, CorporationId>, Taken>();
            var reasonableReaches = new HashMap<Map.Entry<Exclusion, CorporationId>, Map<Integer, Exclusion>>();
            var safeHarbourReaches = new HashMap<Integer, Exclusion>();
            for (int i = 0; i < dividends.size(); i++) {
                var dividend = dividends.get(i);
                if (!reaches(dividend)) {
                    continue;
                }
                if (isYoung) {
                    safeHarbourReaches.put(i, as(dividend, Exclusion.SAFE_HARBOUR_CAPITAL_RETURN));
                }
                if (anyReasonable) {
                    for (var r : reasonableReturns(dividend)) {
                        var key = Map.entry(r.exclusion(), dividend.getCorporationId());
                        reasonable.putIfAbsent(key, r);
                        reasonableReaches
                                .computeIfAbsent(key, _ -> new HashMap<>())
                                .put(i, as(dividend, r.exclusion()));
                    }
                }
            }
            var sources = new ArrayList<ReturnsAllocation.Source>();
            reasonable.forEach((key, r) -> {
                if (r.amount().isPositive()) {
                    sources.add(source(r.amount(), getRequired(reasonableReaches, key)));
                }
            });
            if (isYoung && !safeHarbourReaches.isEmpty()) {
                var sh = safeHarbourCapitalReturn();
                if (sh.isPositive()) {
                    sources.add(source(sh, safeHarbourReaches));
                }
            }
            return sources;
        }

        private ReturnsAllocation.Source source(WorkingMoney amount, Map<Integer, Exclusion> reached) {
            return ReturnsAllocation.Source.builder()
                    .amount(amount)
                    .reaches(reached)
                    .build();
        }

        /**
         * The reasonable returns given that reach the dividend, each its own paragraph's amount and cap: (g)(ii) from
         * 24, or deemed so for the individual's inherited property ((1.1)(b)(iii)); (f)(ii) from 17 to 24, which that
         * deeming, for paragraph (g) only, leaves in place.
         */
        private List<Taken> reasonableReturns(TosiRequest.Dividend dividend) {
            var holding = holding(individual, dividend.getCorporationId());
            var inheritedFrom = deathRule.deemedAgeFrom(dividend);
            var returns = new ArrayList<Taken>();
            if (attained24(individual, inheritedFrom, year)) {
                holding.flatMap(TosiRequest.Holding::findReasonableReturn)
                        .ifPresent(r -> returns.add(Taken.builder()
                                .amount(r.toWorking())
                                .exclusion(Exclusion.REASONABLE_RETURN)
                                .build()));
            }
            if (young(individual, year)) {
                holding.flatMap(TosiRequest.Holding::findReasonableReturnOnArmsLengthCapital)
                        .ifPresent(r -> returns.add(Taken.builder()
                                .amount(r.toWorking())
                                .exclusion(Exclusion.REASONABLE_RETURN_ON_ARMS_LENGTH_CAPITAL)
                                .build()));
            }
            return returns;
        }

        /**
         * "safe harbour capital return, of a specified individual for a taxation year": A x B, B the total of every
         * contribution "in support of a related business", whichever, by its days in the year; one amount for the
         * year, (f)(i) asking only that the amount be one, not that it derive from the business supported. E, the
         * year's days, is every term's, so the total of C x D, exact, is multiplied by A and divided by E once.
         */
        private WorkingMoney safeHarbourCapitalReturn() {
            Rate highest = rates.file().highestIn(year);
            var related = specifiedIndividual(individual, year)
                    ? Set.copyOf(relatedBusinesses(request, individual, allCorporations(request)))
                    : Set.<CorporationId>of();
            Money valueDays = individual.getHoldings().stream()
                    .filter(h -> related.contains(h.getCorporationId()))
                    .flatMap(h -> h.getContributions().stream())
                    .map(c -> c.getValue().times(c.getDaysUsed()))
                    .collect(Money.summing());
            return valueDays.toWorking().times(highest).dividedBy(year.length());
        }
    }

    /**
     * A part of a dividend and the businesses it derives from; null: every business of the payer and of the
     * corporations it holds, in the request asked.
     */
    @Builder
    private record Part(WorkingMoney amount, @Nullable Set<CorporationId> businesses) {

        Part {
            businesses = businesses == null ? null : Set.copyOf(businesses);
        }
    }

    /**
     * The dividend by the businesses its parts derive from ("excluded amount" (e), "to the extent"): each part given,
     * what they leave derived from none; none given, the whole from every business it can derive from.
     */
    private List<Part> parts(TosiRequest.Dividend dividend) {
        Money whole = dividend.getTaxableAmount();
        if (dividend.getDerivedFrom().isEmpty()) {
            return List.of(Part.builder().amount(whole.toWorking()).build());
        }
        var parts = new ArrayList<Part>();
        WorkingMoney rest = whole.toWorking();
        Rate shareTotal = Rate.ZERO;
        var derived = dividend.getDerivedFrom();
        for (int i = 0; i < derived.size(); i++) {
            var from = derived.get(i);
            shareTotal = shareTotal.plus(from.getPart());
            boolean fullOnLast = i == derived.size() - 1 && shareTotal.compareTo(Rate.ONE) >= 0;
            WorkingMoney amount =
                    fullOnLast ? rest.atLeastZero() : whole.toWorking().times(from.getPart());
            parts.add(Part.builder()
                    .amount(amount)
                    .businesses(Set.of(from.getCorporationId()))
                    .build());
            rest = rest.minus(amount);
        }
        if (shareTotal.compareTo(Rate.ONE) < 0 && rest.isPositive()) {
            parts.add(Part.builder().amount(rest).businesses(Set.of()).build());
        }
        return parts;
    }

    @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1.1)(c)", name = "Spouse's excluded amounts")
    private Optional<Exclusion> exclusion(
            TosiRequest request,
            TosiRequest.Dividend dividend,
            @Nullable Set<CorporationId> businesses,
            DeathRule deathRule) {
        Year year = request.getYear();
        var individual = request.getIndividual();
        boolean acquiredOnDeath = dividend.findInheritedFrom().isPresent() || dividend.isInheritedFromParent();
        if (!attainedBefore(individual, rules.getExcludedSharesAge(), year)
                && acquiredOnDeath
                && (dividend.isInheritedFromParent()
                        || individual.isFullTimeStudent()
                        || individual.isDisabilityAmount())) {
            return Optional.of(Exclusion.INHERITED_BEFORE_24);
        }
        var own = own(request, request.getIndividual(), deathRule, dividend, businesses, year);
        if (own.isPresent()) {
            return own;
        }
        return spouses(request).stream()
                .filter(s -> s.reaches().test(dividend))
                .filter(s -> own(s.asOf(), s.individual(), DeathRule.NONE, dividend, businesses, s.year())
                        .isPresent())
                .map(Spouse::as)
                .findFirst();
    }

    /**
     * Of the corporations given, those carrying on a related business of the individual's ("related business"): one in
     * which a source individual is actively engaged on a regular basis ((a)(ii)), or whose shares, and property
     * deriving its value from them, the source individuals own together of 10% or more of the value of all its issued
     * shares ((c): 0.1A ≤ B + C, B "the total fair market value of property described in clause (i)(A)", whoever of
     * them owns it).
     */
    private List<CorporationId> relatedBusinesses(
            TosiRequest request, TosiRequest.Individual individual, Set<CorporationId> corporations) {
        var sources = individual.getSourceIndividuals();
        return corporations.stream()
                .map(id -> corporation(request, id))
                .flatMap(Optional::stream)
                .filter(TosiRequest.Corporation::isCarriesOnBusiness)
                .filter(business -> business.getActivelyEngaged().stream().anyMatch(sources::contains)
                        || changes(request).stream()
                                .anyMatch(at -> sources.stream()
                                                .map(source -> valueOwned(
                                                        request, source, business.getId(), at, new HashSet<>()))
                                                .reduce(Rate.ZERO, Rate::plus)
                                                .compareTo(rules.getRelatedBusinessShare())
                                        >= 0))
                .map(TosiRequest.Corporation::getId)
                .toList();
    }

    /**
     * The days the holdings may change in the year, January 1 and each holding's start or the day after its end: "at
     * any time in the year", as each holds until the next.
     */
    private Set<LocalDate> changes(TosiRequest request) {
        Year year = request.getYear();
        var days = new TreeSet<LocalDate>();
        days.add(year.atDay(1));
        for (var c : request.getCorporations()) {
            for (var holder : c.getShareholders()) {
                holder.findFromDate().filter(d -> Year.from(d).equals(year)).ifPresent(days::add);
                holder.findToDate()
                        .map(d -> d.plusDays(1))
                        .filter(d -> Year.from(d).equals(year))
                        .ifPresent(days::add);
            }
        }
        return days;
    }

    /** Every corporation in the request. */
    private Set<CorporationId> allCorporations(TosiRequest request) {
        return request.getCorporations().stream()
                .map(TosiRequest.Corporation::getId)
                .collect(toCollection(LinkedHashSet::new));
    }

    /** The payer and the corporations whose shares it holds, directly or through others. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1.1)(d)", name = "Amounts derived from a business")
    private Set<CorporationId> heldThrough(TosiRequest request, CorporationId payer) {
        var held = new LinkedHashSet<CorporationId>();
        held.add(payer);
        boolean grew = true;
        while (grew) {
            grew = false;
            for (var c : request.getCorporations()) {
                if (!held.contains(c.getId())
                        && c.getShareholders().stream()
                                .flatMap(h -> h.findCorporationId().stream())
                                .anyMatch(held::contains)) {
                    grew = held.add(c.getId());
                }
            }
        }
        return held;
    }

    /**
     * The part of the corporation's shares' value the person owns, directly (B) and through the shares of corporations
     * holding it, each by its part of the value it holds (C), on the day.
     */
    private Rate valueOwned(
            TosiRequest request, PersonId person, CorporationId corporationId, LocalDate at, Set<CorporationId> seen) {
        if (!seen.add(corporationId)) {
            return Rate.ZERO;
        }
        Rate owned = Rate.ZERO;
        for (var holder : corporation(request, corporationId)
                .map(TosiRequest.Corporation::getShareholders)
                .orElse(List.of())) {
            if (!holder.heldOn(at)) {
                continue;
            }
            if (holder.findPersonId().filter(person::equals).isPresent()) {
                owned = owned.plus(holder.getValue());
            }
            var through = holder.findCorporationId();
            if (through.isPresent()) {
                owned = owned.plus(
                        holder.getValue().times(valueOwned(request, person, through.get(), at, new HashSet<>(seen))));
            }
        }
        return owned;
    }

    private Optional<TosiRequest.Corporation> corporation(TosiRequest request, CorporationId id) {
        var corps = request.getCorporations();
        for (int i = 0; i < corps.size(); i++) {
            var c = corps.get(i);
            if (c.getId().equals(id)) {
                return Optional.of(c);
            }
        }
        return Optional.empty();
    }

    /**
     * The individual's own exclusion, if any, in the year: from 17, not from a related business ((e)(i)) or only from
     * excluded businesses ((e)(ii)), each related business the dividend derives from one the individual is engaged in
     * (their own hours or years, or the deceased's five years (1.1)(b)(ii) deems theirs); from 24, or deemed so on the
     * property inherited from the deceased ((1.1)(b)(iii)), on excluded shares ((g)(i)).
     */
    private Optional<Exclusion> own(
            TosiRequest request,
            TosiRequest.Individual individual,
            DeathRule deathRule,
            TosiRequest.Dividend dividend,
            @Nullable Set<CorporationId> businesses,
            Year year) {
        CorporationId payer = dividend.getCorporationId();
        if (attainedBefore(individual, rules.getAdultAge(), year)) {
            // "related business" and "source individual" are "in respect of a specified individual": a spouse who
            // isn't one ((1.1)(c)) has no related business, so nothing is derived from one.
            var related = specifiedIndividual(individual, year)
                    ? relatedBusinesses(
                            request, individual, businesses == null ? heldThrough(request, payer) : businesses)
                    : List.<CorporationId>of();
            if (related.isEmpty()) {
                return Optional.of(Exclusion.NOT_FROM_RELATED_BUSINESS);
            }
            var deemedEngaged = deathRule.deemedEngaged();
            if (related.stream()
                    .allMatch(business -> engaged(individual, business) || deemedEngaged.contains(business))) {
                return Optional.of(Exclusion.EXCLUDED_BUSINESS);
            }
        }
        var corporation = corporation(request, payer);
        boolean excludedShares = holding(individual, payer)
                        .filter(h -> tenPercentOrMore(individual.getId(), h))
                        .isPresent()
                && corporation
                        .filter(c -> lessThanServicesShareFromServices(c, dividend, year)
                                && !c.isProfessionalCorporation()
                                && ownBusinessIncome(c, dividend, year))
                        .isPresent();
        return attained24(individual, deathRule.deemedAgeFrom(dividend), year) && excludedShares
                ? Optional.of(Exclusion.EXCLUDED_SHARES)
                : Optional.empty();
    }

    /**
     * "excluded shares" (a)(i): less than 90% of its business income from the provision of services, for its relevant
     * taxation year; as found, where no taxation year is given.
     */
    private boolean lessThanServicesShareFromServices(
            TosiRequest.Corporation corporation, TosiRequest.Dividend dividend, Year year) {
        return relevantYear(corporation, dividend, year)
                .map(y -> y.lessThanFromServices(rules.getServicesIncomeShare()))
                .orElse(!corporation.isServicesIncome());
    }

    /**
     * "excluded shares" (c): all or substantially all of its income "for the relevant taxation year in subparagraph
     * (a)(i)" not derived from related businesses other than its own: as that year gives it, else as the corporation
     * does.
     */
    private boolean ownBusinessIncome(TosiRequest.Corporation corporation, TosiRequest.Dividend dividend, Year year) {
        return relevantYear(corporation, dividend, year)
                .flatMap(TosiRequest.TaxationYear::findOwnBusinessIncome)
                .orElse(corporation.isOwnBusinessIncome());
    }

    /**
     * "excluded shares" (a)(i)'s taxation year: "the last taxation year of the corporation that ends at or before that
     * time" (a year ending on the day the dividend is received hasn't ended at that time), or, with none, "the taxation
     * year of the corporation that includes that time"; none given: none.
     */
    private Optional<TosiRequest.TaxationYear> relevantYear(
            TosiRequest.Corporation corporation, TosiRequest.Dividend dividend, Year year) {
        LocalDate day =
                dividend.findReceivedOn().filter(d -> Year.from(d).equals(year)).orElse(year.atDay(1));
        var years = corporation.getTaxationYears();
        return years.stream()
                .filter(y -> y.getEnd().isBefore(day))
                .max(Comparator.comparing(TosiRequest.TaxationYear::getEnd))
                .or(() -> years.stream()
                        .filter(y -> !y.getEnd().isBefore(day))
                        .min(Comparator.comparing(TosiRequest.TaxationYear::getEnd)));
    }

    /** "excluded business": 20 hours a week in the year in the business ((1.1)(a)), or five earlier years. */
    private boolean engaged(TosiRequest.Individual individual, CorporationId business) {
        return holding(individual, business)
                .filter(h -> h.getAverageWeeklyHours().compareTo(rules.getActivelyEngagedHours()) >= 0
                        || h.getPriorYearsActivelyEngaged() >= rules.getActivelyEngagedYears())
                .isPresent();
    }

    /**
     * The deceased "was actively engaged ... in the activities of a business throughout five previous taxation years"
     * ((1.1)(b)(ii)): previous to the year, any five; their facts are of their last taxation year, the year of the
     * death, which counts where it's before the year, by its 20 hours ((1.1)(a): averaged over the part of the year the
     * business operates, the weeks after the death at none).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1.1)(b)", name = "Property acquired on a death")
    private boolean engagedFiveYears(TosiRequest.Individual deceased, CorporationId business, Year year) {
        boolean lastYearCounts =
                deceased.findDeathDate().map(Year::from).filter(year::isAfter).isPresent();
        return holding(deceased, business)
                .filter(h -> h.getPriorYearsActivelyEngaged()
                                + (lastYearCounts
                                                && h.getAverageWeeklyHours().compareTo(rules.getActivelyEngagedHours())
                                                        >= 0
                                        ? 1
                                        : 0)
                        >= rules.getActivelyEngagedYears())
                .isPresent();
    }

    /**
     * Attained 24 before the year, or from 17 deemed so, for paragraph (g) whole, for property inherited from one who
     * had ((1.1)(b)(iii)): an age they attained, so by their death.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1.1)(b)", name = "Property acquired on a death")
    private boolean attained24(
            TosiRequest.Individual individual, TosiRequest.@Nullable Individual inheritedFrom, Year year) {
        if (attainedBefore(individual, rules.getExcludedSharesAge(), year)) {
            return true;
        }
        return inheritedFrom != null
                && attainedBefore(individual, rules.getAdultAge(), year)
                && attainedBefore(inheritedFrom, rules.getExcludedSharesAge(), year)
                && inheritedFrom
                        .findDeathDate()
                        .map(death -> !inheritedFrom
                                .getBirthDate()
                                .plusYears(rules.getExcludedSharesAge())
                                .isAfter(death))
                        .orElse(true);
    }

    /** From 17 to 24 before the year: (f). */
    private boolean young(TosiRequest.Individual individual, Year year) {
        return attainedBefore(individual, rules.getAdultAge(), year)
                && !attainedBefore(individual, rules.getExcludedSharesAge(), year);
    }

    private Optional<TosiRequest.Holding> holding(TosiRequest.Individual individual, CorporationId payer) {
        var holdings = individual.getHoldings();
        for (int i = 0; i < holdings.size(); i++) {
            var h = holdings.get(i);
            if (h.getCorporationId().equals(payer)) {
                return Optional.of(h);
            }
        }
        return Optional.empty();
    }

    /** "Has attained the age of n years before the year": by December 31 of the year before. */
    private boolean attainedBefore(TosiRequest.Individual individual, int age, Year year) {
        return individual.getBirthDate().plusYears(age).isBefore(year.atDay(1));
    }

    private Year lastYear(TosiRequest.Individual deceased, Year year) {
        return deceased.findDeathDate().map(Year::from).orElse(year);
    }

    /**
     * "Excluded shares" (b): shares owned by the individual that give 10% or more of the votes at an annual meeting and
     * have 10% or more of the fair market value of all the corporation's issued shares, from its shareholdings exactly
     * where given (no rounding of a share decides the threshold), else the votes and value given.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded shares\"", name = "Excluded shares")
    private boolean tenPercentOrMore(PersonId individual, TosiRequest.Holding holding) {
        var held = holding.findShareholdings();
        if (held.isEmpty()) {
            return holding.findVotes().orElse(Rate.ZERO).compareTo(rules.getExcludedSharesShare()) >= 0
                    && holding.findValue().orElse(Rate.ZERO).compareTo(rules.getExcludedSharesShare()) >= 0;
        }
        var classes = new HashMap<ShareClassId, ShareClass>();
        held.get().getShareClasses().forEach(k -> classes.put(k.getId(), k));
        BigDecimal votes = BigDecimal.ZERO;
        BigDecimal value = BigDecimal.ZERO;
        for (var k : held.get().getShareClasses()) {
            votes = k.isVoting() ? votes.add(k.getIssuedShares()) : votes;
            value = value.add(k.getFairMarketValuePerShare().value().multiply(k.getIssuedShares()));
        }
        BigDecimal ownVotes = BigDecimal.ZERO;
        BigDecimal ownValue = BigDecimal.ZERO;
        for (var h : held.get().getShareholders()) {
            if (h.getHolderId().findPerson().filter(individual::equals).isPresent()) {
                var k = getRequired(classes, h.getShareClassId());
                ownVotes = k.isVoting() ? ownVotes.add(h.getShares()) : ownVotes;
                ownValue = ownValue.add(k.getFairMarketValuePerShare().value().multiply(h.getShares()));
            }
        }
        // A threshold, not a quotient: where no vote can be cast, or every share is worth nil, nil is 10% of nil.
        BigDecimal share = rules.getExcludedSharesShare().value();
        return ownVotes.compareTo(votes.multiply(share)) >= 0 && ownValue.compareTo(value.multiply(share)) >= 0;
    }
}
