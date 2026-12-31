package com.jagsits.financial.planning.shareholder;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.solver.Solver;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.EstateTaxationYears;
import com.jagsits.financial.estate.SharesAtDeath;
import com.jagsits.financial.estate.SharesAtDeathCalculator;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.estate.SharesAtDeathPolicy;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.PersonalTaxResponse;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.PersonsExcludedDividends;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.projector.ClosingFreezeClasses;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.corporation.projector.DividendsOnClasses;
import com.jagsits.financial.planning.corporation.projector.WindUpLosses;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.funding.DividendReceived;
import com.jagsits.financial.planning.household.projector.AccountSimulation.AccountsYear;
import com.jagsits.financial.planning.household.projector.ReturnAmounts;
import com.jagsits.financial.planning.person.Taxpayer;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * At the plan's last death, the household's private-company shares, valued at the year end (ShareValues). What the
 * household's people hold (an earlier death's shares passed on at cost) is the last to die's, taxed as sold on their
 * final return (their year's incomes with the gain); the rest is the way of the double tax, the loss carry-back and the
 * 50% solution leaving the heirs the most (SharesAtDeath's strategy). A dependant's shares aren't the estate's. The
 * gain is on the shares' value immediately before the death, which the calculator works from the corporations as they
 * stood then and their policies (s. 70(5.3)); the estate's cost is that value, and it's paid what the corporations pay
 * out with them.
 */
@RequiredArgsConstructor
public final class SharesAtLastDeath {

    private final CorporateTaxCalculator corporateTax;

    private final SharesAtDeathCalculator sharesAtDeath;
    private final LawChanges lawChanges;
    private final SharesAtDeathPolicy policy;

    /**
     * The shares the run worked out before (its ending worked again), each one's calculator answer taken again where
     * its request is asked again: the calculator is a function of its request, so an equal request's answer is the
     * same.
     */
    private final List<Result> before;

    /**
     * One deceased's shares, the way taken (the calculator's strategy's).
     *
     * @param value           what the corporations' payouts give them
     * @param gain            their gain at death on the final return, the calculator's capitalGain: their value
     *                        immediately before the death less their cost base
     * @param capitalLossesTransferred the estate's capital losses elected the deceased's (s. 164(6)(c)), the way's,
     *                        filed apart from the shares' rows (s. 164(6)(f))
     * @param finalReturnTax  the household's tax with gain and capitalLossesTransferred on the final return more than
     *                        without them
     * @param estateTax       the estate's own tax on the wind-up's dividends and its gain on the shares
     * @param primaryWill     the part of value under the primary will (the holdings' passesBy), probated
     * @param paid            what the wind-ups pay them the way taken once the corporations' refund kept settles, the
     *                        calculator's paid: value less the refund they keep (s. 129(1): more where given or other
     *                        holders' dividends bring less of it; less where the 50% solution or a holder
     *                        corporation's lower Part IV leaves them more), their Part III.1 tax the shares bear (s.
     *                        185.1(1)(a)), and what given distributions were to pay past the corporations' means, not
     *                        paid (its corporations statute)
     * @param estateReturn    the estate's T3 for its taxation year with the wind-ups the way taken, the calculator's:
     *                        its other income (a CPP death benefit it keeps), the dividends and its gain or loss on the
     *                        shares; estateTax is the part on the shares (the whole less its other income's alone)
     */
    @Builder(toBuilder = true)
    public record Shares(
            Money value,
            Money gain,
            Money capitalLossesTransferred,
            Money finalReturnTax,
            Money estateTax,
            SharesAtDeath.@Nullable Way way,
            Money primaryWill,
            Money paid,
            @Nullable GraduatedRateEstateTax estateReturn) {

        public static final Shares NONE = Shares.builder()
                .value(Money.ZERO)
                .gain(Money.ZERO)
                .capitalLossesTransferred(Money.ZERO)
                .finalReturnTax(Money.ZERO)
                .estateTax(Money.ZERO)
                .primaryWill(Money.ZERO)
                .paid(Money.ZERO)
                .build();

        public Shares {
            requireNonNull(value);
            requireNonNull(paid);
            requireNonNull(primaryWill);
            requireNonNull(gain);
            requireNonNull(capitalLossesTransferred);
            requireNonNull(finalReturnTax);
            requireNonNull(estateTax);
        }

        public Optional<SharesAtDeath.Way> findWay() {
            return Optional.ofNullable(way);
        }

        SharesAtDeath.Way getWay() {
            return findWay().orElseThrow(() -> new IllegalStateException("No shares, so no way taken"));
        }

        public Money tax() {
            return finalReturnTax.plus(estateTax);
        }

        /** What reaches the heirs: what's paid. */
        public Money toHeirs() {
            return paid;
        }

        /**
         * The part of toHeirs under the primary will: what comes off value once the refund kept settles (value less
         * paid) comes off each will's part by its value.
         */
        public Money primaryWillToHeirs() {
            return value.isPositive()
                    ? primaryWill.minus(value.minus(paid)
                            .proRata(primaryWill, value)
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    : primaryWill;
        }
    }

    /**
     * The deceased's shares, and the tables read.
     *
     * @param familyShares what the dependants' shares (a freeze's new shares among them) get of the same payouts:
     *     theirs already, outside the estate and not taxed at the death
     * @param request      the shares at death calculator's request whose answer the shares are; none without shares
     * @param answer       the calculator's answer to {@code request}; none without shares
     * @param finalReturns its response's finalReturns: the household's returns with every deceased's gain the way
     *     taken; none without shares
     * @param inKindToHolders the corporations whose policies in force the wind-ups the way taken distribute to the
     *     holders in kind (s. 84(2)): those wound up to their holders, and the subsidiaries distributing their property
     *     to one of them under s. 88(1); a policy of another is surrendered on its winding-up into its parent
     * @param estatesPolicies by deceased, by year, what policies bring their estate in the plan's years after an
     *     earlier death's wind-up (the projection's, none until it gives them): a claim payable to it, less, for one it
     *     took in kind, its value at the wind-up (counted in the payout), less the premiums it pays; what's paid after
     *     the plan's last year in that year
     * @param unsettled the calculator's warnings of its searches that stopped short ({@link Solver}): the refund kept's,
     *     the line 100 searches', those of the returns and wind-ups it filed
     */
    @Builder(toBuilder = true)
    public record Result(
            Map<PersonId, Shares> shares,
            Money familyShares,
            TablesUsed tables,
            @Nullable SharesAtDeathRequest request,
            @Nullable SharesAtDeath answer,
            @Nullable PersonalTaxResponse finalReturns,
            Set<CorporationId> inKindToHolders,
            Map<PersonId, Map<Year, Money>> estatesPolicies,
            List<Warning> unsettled) {

        public static final Result NONE = Result.builder()
                .shares(Map.of())
                .familyShares(Money.ZERO)
                .tables(TablesUsed.NONE)
                .inKindToHolders(Set.of())
                .estatesPolicies(Map.of())
                .build();

        public static ResultBuilder builder() {
            return new ResultBuilder().unsettled(List.of());
        }

        public Result {
            unsettled = List.copyOf(unsettled);
            shares = Map.copyOf(shares);
            inKindToHolders = Set.copyOf(inKindToHolders);
            var byDeceased = new LinkedHashMap<PersonId, Map<Year, Money>>();
            estatesPolicies.forEach((deceased, byYear) -> byDeceased.put(deceased, Map.copyOf(byYear)));
            estatesPolicies = Collections.unmodifiableMap(byDeceased);
            requireNonNull(familyShares);
            requireNonNull(tables);
        }

        /** What the deceased's estate's policies have brought it by the end of the year (estatesPolicies). */
        public Money estatesPolicies(PersonId deceased, Year by) {
            return estatesPolicies.getOrDefault(deceased, Map.of()).entrySet().stream()
                    .filter(e -> !e.getKey().isAfter(by))
                    .map(Map.Entry::getValue)
                    .collect(Money.summing());
        }

        /** {@code incomes} with each deceased's gain at death and the estate's losses elected theirs, apart. */
        public Map<PersonId, ReturnAmounts> withGains(Map<PersonId, ReturnAmounts> incomes) {
            var withGains = new LinkedHashMap<>(incomes);
            shares.forEach((person, held) -> {
                var own = withGain(withGains, person, held.gain());
                withGains.put(
                        person,
                        own.withCapitalLossesTransferred(
                                own.capitalLossesTransferred().plus(held.capitalLossesTransferred())));
            });
            return withGains;
        }

        public Money finalReturnTax() {
            return shares.values().stream().map(Shares::finalReturnTax).collect(Money.summing());
        }

        public Optional<SharesAtDeathRequest> findRequest() {
            return Optional.ofNullable(request);
        }

        public Optional<PersonalTaxResponse> findFinalReturns() {
            return Optional.ofNullable(finalReturns);
        }

        /**
         * The request finalReturns answers: the request's finalReturns with each deceased's gain at death on their
         * shares (Schedule 3's shares line) and the estate's capital losses elected theirs apart, as the response
         * gives them (capitalGain, capitalLossesTransferred); none without shares.
         */
        public Optional<PersonalTaxRequest> findFinalReturnsRequest() {
            return findRequest().map(asked -> {
                var household = asked.getFinalReturns();
                return household.withPeople(household.getPeople().stream()
                        .map(p -> Optional.ofNullable(shares.get(p.getId()))
                                .map(held -> p.withSharesGainOrLoss(
                                                p.getSharesGainOrLoss().plus(held.gain()))
                                        .withCapitalLossesTransferred(
                                                p.getCapitalLossesTransferred().plus(held.capitalLossesTransferred())))
                                .orElse(p))
                        .toList());
            });
        }

        public Money estateTax() {
            return shares.values().stream().map(Shares::estateTax).collect(Money.summing());
        }
    }

    /**
     * Post-mortem pipeline facts for the last death (ITA ss. 84.1, 84(2), 40(1)): offered on every holding when every
     * corporation is wholly held by its deceased taxpayer.
     */
    @Builder(toBuilder = true)
    public record PipelinePlan(boolean distributedOnWindingUp, Money outlaysAndExpenses) {

        public PipelinePlan {
            requireNonNull(outlaysAndExpenses);
        }
    }

    /**
     * The redemptions of earlier estates' shares a year's call asks (s. 84(3)), and the ways held for their deceased.
     *
     * @param byCorporation by corporation, the redemption of an earlier estate's shares of a corporation it holds in part,
     *     each deceased's holding of it redeemed in place of wound up
     * @param ways          by the deceased, the way their estate takes their shares out, given on each of their holdings
     *     (SharesAtDeathCalculator.Holding.way): held where the run retyped a redemption's eligible part, so the retype
     *     can't flip it (docs/model/shares-at-death.md, In the projection); none, the policy's
     */
    @Builder
    public record Redemptions(
            Map<CorporationId, SharesAtDeathCalculator.Redemption> byCorporation,
            Map<PersonId, SharesAtDeath.Way> ways) {

        /** None asked: a last death's call. */
        public static final Redemptions NONE =
                Redemptions.builder().byCorporation(Map.of()).ways(Map.of()).build();

        public Redemptions {
            byCorporation = Map.copyOf(byCorporation);
            ways = Map.copyOf(ways);
        }
    }

    /**
     * What each person who dies in the plan received on the corporations' shares through their death, and what places
     * it on the classes they hold at it (DividendsOnClasses).
     *
     * @param entered  the plan's corporations, their holders as entered
     * @param shareholders their holders by day
     * @param received by corporation, what each person who dies in the plan received on its shares through their
     *     death, as received (CorporateSimulation.receivedOnSharesThroughDeaths)
     * @param excluded by corporation, what s. 112(3.01) leaves out of a person's capital dividends on its shares
     */
    @Builder
    public record ReceivedOnShares(
            List<Corporation> entered,
            Shareholders shareholders,
            Map<CorporationId, List<DividendReceived>> received,
            Map<CorporationId, PersonsExcludedDividends> excluded) {

        public ReceivedOnShares {
            entered = List.copyOf(entered);
            requireNonNull(shareholders);
            received = Map.copyOf(received);
            excluded = Map.copyOf(excluded);
        }

        private PersonsExcludedDividends excluded(CorporationId id) {
            return getRequired(excluded, id);
        }

        private Corporation entered(CorporationId id) {
            return entered.stream()
                    .filter(c -> c.getId().equals(id))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("No corporation " + id));
        }
    }

    /**
     * Inputs to {@link #of(Inputs)}.
     *
     * @param windUpDay the day the estate winds the corporations up, in its first three taxation years
     * @param ranOn the corporations' years past the plan's end to the wind-up day (WindUpLosses.runTo): the wind-up is
     *     worked from the last, its own year where the day isn't a January 1, else from its year end
     * @param policies the corporations' policies the calculator values the shares with immediately before the deaths
     *     (s. 70(5.3))
     * @param policiesAtTheWindUp each corporation's policies still in force at the estate's wind-up (their insured
     *     alive then), at their figures that day, which the wind-up disposes of (s. 148(7), 84(2)(a))
     * @param returnAmounts the year's return amounts the household's final returns are filed on, without the shares:
     *     the last year's as reworked, with the real estate's gains at the death (ProjectedPlan reads the year's
     *     returns from the calculator's finalReturns)
     * @param estatesFirstYears by the deceased, what their estate's first T3 has besides the wind-ups' dividends where
     *     the wind-ups are on it (the CPP death benefit it keeps, the will's gifts), its year end the calculator's
     * @param pipeline post-mortem pipeline facts when offered at the last death; empty otherwise
     * @param receivedOnShares what each person who dies in the plan received on the corporations' shares through
     *     their death, and what places it on the classes they hold at it
     * @param redemptions the redemptions of earlier estates' shares of corporations they hold in part (s. 84(3)), and
     *     the ways held for their deceased; none at the last death
     */
    @Builder(toBuilder = true)
    public record Inputs(
            List<Corporation> corporations,
            Map<CorporationId, FrozenShares> frozen,
            List<Taxpayer> taxpayers,
            Set<PersonId> dependants,
            LifeEvents events,
            Year year,
            boolean lastDeath,
            LocalDate windUpDay,
            List<CorporationsYear> ranOn,
            CorporationsYear corporationsYear,
            List<SharesAtDeathCalculator.LifeInsurancePolicy> policies,
            Map<CorporationId, List<WindUpYear.LifeInsurancePolicy>> policiesAtTheWindUp,
            AccountsYear accounts,
            ReturnsTax householdTax,
            Map<PersonId, ReturnAmounts> returnAmounts,
            InflationIndex inflation,
            WindUpLosses windUpLosses,
            Map<PersonId, SharesAtDeathCalculator.Estate> estatesFirstYears,
            @Nullable PipelinePlan pipeline,
            ReceivedOnShares receivedOnShares,
            Redemptions redemptions) {

        public static InputsBuilder builder() {
            return new InputsBuilder().ranOn(List.of()).redemptions(Redemptions.NONE);
        }

        public Inputs {
            corporations = List.copyOf(corporations);
            frozen = Maps.copyOf(frozen);
            taxpayers = List.copyOf(taxpayers);
            dependants = Set.copyOf(dependants);
            requireNonNull(events);
            requireNonNull(year);
            requireNonNull(windUpDay);
            ranOn = List.copyOf(ranOn);
            requireNonNull(corporationsYear);
            policies = List.copyOf(policies);
            policiesAtTheWindUp = Maps.copyOf(policiesAtTheWindUp);
            requireNonNull(accounts);
            requireNonNull(householdTax);
            returnAmounts = Maps.copyOf(returnAmounts);
            requireNonNull(inflation);
            requireNonNull(windUpLosses);
            estatesFirstYears = Maps.copyOf(estatesFirstYears);
            requireNonNull(receivedOnShares);
            requireNonNull(redemptions);
        }
    }

    /**
     * The year's deaths' shares: at the last death the household's (those taxed at an earlier death left to that
     * estate, which left the household: not the family's, docs/model/estates.md); at an earlier one, the shares of a
     * deceased with no spouse to inherit them (InheritedShares), deemed sold on their final return (s. 70(5)) and their
     * estate's from then.
     */
    public Result of(Inputs input) {
        return valued(input);
    }

    /**
     * The corporations standing at the year's deaths, those the estate winds up: one wound up and dissolved before a
     * death (its closing, Shareholders.closedBefore, or an earlier death's estate's wind-up of it,
     * LifeEvents.dissolvedOn) paid out all it had then, and neither its shares nor its accounts
     * are anyone's property at the death (s. 70(5)), nor its parent's to wind up again (an RDTOH left in it on paying
     * out before the winding-up isn't the parent's, s. 88(1)(e.2), 87(2)(aa)). A plan's deaths fall on their last
     * year's December 31 (Taxpayer.ownEvents), so the year's deaths are on one day and the corporations stood alike
     * immediately before each: no atDeaths entry is needed for one closed between two of them.
     */
    private static List<Corporation> standingAt(
            List<Corporation> corporations, LifeEvents events, List<PersonId> deceased) {
        LocalDate death = deceased.stream()
                .map(events::getDeath)
                .max(Comparator.naturalOrder())
                .orElseThrow();
        return corporations.stream()
                .filter(c ->
                        !Shareholders.closedBefore(events.findClosing(c.getId()).orElse(null), death)
                                && !events.dissolvedOn(c.getId(), death))
                .toList();
    }

    /**
     * The year's deaths' shares: the calculator chooses each s. 88(1) subsidiary's route within its request; one
     * outside it winds up the way paying its parent's holders the most (ShareValues, docs/model/shares-at-death.md).
     */
    private Result valued(Inputs input) {
        var planCorporations = input.corporations();
        var frozen = input.frozen();
        var taxpayers = input.taxpayers();
        var dependants = input.dependants();
        var events = input.events();
        var year = input.year();
        boolean lastDeath = input.lastDeath();
        var windUpDay = input.windUpDay();
        var ranOn = input.ranOn();
        var corporationsYear = input.corporationsYear();
        var policiesAtTheWindUp = input.policiesAtTheWindUp();
        var windUpLosses = input.windUpLosses();
        var pipeline = input.pipeline();
        var receivedOnShares = input.receivedOnShares();
        var redemptions = input.redemptions();
        var deceased = taxpayers.stream()
                .map(Taxpayer::getId)
                .filter(p -> events.diesIn(p, year))
                .filter(p -> lastDeath || InheritedShares.heir(events, p).isEmpty())
                .toList();
        if (planCorporations.isEmpty() || deceased.isEmpty()) {
            return Result.NONE;
        }
        var standing = standingAt(planCorporations, events, deceased);
        // One closing on the deaths' day stands at them, wound up and dissolved by its end: the deceased's shares are
        // valued with it as it stood (atDeath), and the estate's wind-up doesn't wind it up again: the shares of the
        // others it held are its parent's from the day after, distributed to it as they are (s. 88(1)(a), (c)).
        var closingAtTheDeaths = standing.stream()
                .filter(c -> corporationsYear.beforeClosing().containsKey(c.getId()))
                .toList();
        var corporations = closingAtTheDeaths.isEmpty()
                ? standing
                : Shareholders.AS_ENTERED
                        .woundUp(standing, events)
                        .woundUpBy(
                                standing,
                                deceased.stream()
                                        .map(events::getDeath)
                                        .max(Comparator.naturalOrder())
                                        .orElseThrow()
                                        .plusDays(1))
                        .stream()
                        .filter(c -> !corporationsYear.beforeClosing().containsKey(c.getId()))
                        .toList();
        if (corporations.isEmpty()) {
            return Result.NONE;
        }
        var ranTo = ranOn.isEmpty() || !ranOn.getLast().year().equals(Year.from(windUpDay)) ? null : ranOn.getLast();
        var yearEnds = new ArrayList<CorporationsYear>();
        yearEnds.add(corporationsYear);
        yearEnds.addAll(ranTo == null ? ranOn : ranOn.subList(0, ranOn.size() - 1));
        var winding = new ShareValues(
                corporateTax,
                corporations,
                yearEnds.getLast().atYearEnd(),
                Year.from(windUpDay),
                frozen,
                lawChanges,
                windUpLosses,
                ranTo,
                policiesAtTheWindUp);
        // Their value immediately before the death (s. 70(5)) is the calculator's, from the year end's corporations
        // (atDeath where the wind-up is later than the day after) and their policies; with one closing on the deaths'
        // day, from their year of the deaths as they stood at its end.
        var asStood = !closingAtTheDeaths.isEmpty()
                ? ShareValues.atTheDeaths(
                        corporateTax, standing, corporationsYear.atYearEnd(), frozen, lawChanges, windUpLosses)
                : ranOn.isEmpty()
                        ? null
                        : new ShareValues(
                                corporateTax,
                                corporations,
                                corporationsYear.atYearEnd(),
                                year.plusYears(1),
                                frozen,
                                lawChanges,
                                windUpLosses,
                                null);
        Set<PersonId> household = taxpayers.stream().map(Taxpayer::getId).collect(toSet());
        // Each deceased's holders of each corporation: their parts under the primary will are read off the wind-up.
        var kept = new LinkedHashMap<PersonId, Map<Corporation, Set<PartyId>>>();
        var requested = new LinkedHashMap<PersonId, Map<CorporationId, SharesAtDeathCalculator.Holding>>();
        var otherHolders = new LinkedHashMap<Corporation, List<OtherHolder>>();
        for (var corporation : corporations) {
            var freeze = Optional.ofNullable(frozen.get(corporation.getId()));
            var holders = new LinkedHashSet<PartyId>();
            corporation.getShareholders().forEach(h -> holders.add(h.getHolderId()));
            freeze.ifPresent(f -> holders.addAll(f.newShares().keySet()));
            var costs = new LinkedHashMap<PersonId, Money>();
            for (var shareholder : corporation.getShareholders()) {
                shareholder
                        .getHolderId()
                        .findPerson()
                        .filter(household::contains)
                        .ifPresent(holder -> costs.merge(
                                holder,
                                shareholder.getHoldings().stream()
                                        .map(Corporation.Holding::getAdjustedCostBase)
                                        .collect(Money.summing()),
                                Money::plus));
            }
            freeze.ifPresent(f -> {
                f.newCostBases()
                        .keySet()
                        .forEach(holder -> holder.findPerson()
                                .filter(household::contains)
                                .ifPresent(person -> costs.merge(person, f.newSharesCost(holder), Money::plus)));
                var frozenOf = ShareValues.frozenOf(corporation, f);
                f.frozen()
                        .keySet()
                        .forEach(person -> costs.computeIfPresent(person, (_, acb) -> {
                            Money asExchanged = ShareValues.frozenCostOf(corporation, person, frozenOf);
                            return acb.minus(asExchanged).plus(f.frozenCostLeft(person, asExchanged));
                        }));
                f.costBaseAdded()
                        .forEach((holder, byClass) -> holder.findPerson()
                                .filter(household::contains)
                                .ifPresent(person -> costs.merge(person, Money.sum(byClass.values()), Money::plus)));
            });
            costs.forEach((holder, cost) -> {
                // An earlier death's shares rolled to a spouse are the heir's (s. 70(6)).
                PersonId owner = InheritedShares.holderIn(events, holder, year);
                if (!deceased.contains(owner)) {
                    return;
                }
                holders.remove(holder);
                // A holding is all of a holder's shares of one corporation, an heir's own and those inherited
                // together; only those of one class are identical properties, their cost averaged (s. 47(1)).
                requested
                        .computeIfAbsent(owner, _ -> new LinkedHashMap<>())
                        .merge(
                                corporation.getId(),
                                winding.holding(corporation, holder, owner, cost),
                                SharesAtLastDeath::merged);
                kept.computeIfAbsent(owner, _ -> new LinkedHashMap<>())
                        .computeIfAbsent(corporation, _ -> new LinkedHashSet<>())
                        .add(holder);
            });
            // The other holders' shares, wound up: a dependant's at the last death, the family's, and a trust's, which
            // stays the trust's, held for its beneficiaries, the plan's people; a surviving holder's at an earlier one;
            // a corporation's; an earlier estate's that left the household, not the family's (docs/model/estates.md).
            for (var holder : holders) {
                boolean family = lastDeath
                        && (holder.findTrust().isPresent()
                                || holder.findPerson()
                                        .map(p -> household.contains(p) ? InheritedShares.holderIn(events, p, year) : p)
                                        .filter(dependants::contains)
                                        .isPresent());
                otherHolders
                        .computeIfAbsent(corporation, _ -> new ArrayList<>())
                        .add(OtherHolder.builder().holder(holder).family(family).build());
            }
        }
        // The dividends each deceased received on their shares, which s. 112(3)(a) takes off their loss at the death.
        var byId = corporations.stream().collect(toMap(Corporation::getId, c -> c));
        requested.forEach((owner, byCorporation) -> byCorporation.replaceAll((id, holding) -> withDividendsReceived(
                holding, getRequired(byId, id), owner, frozen.get(id), events, receivedOnShares)));
        // A corporation an earlier estate holds part of redeems its shares, running on (s. 84(3)); the way held is
        // given
        // on each of the deceased's holdings.
        requested.forEach((owner, byCorporation) -> byCorporation.replaceAll((id, holding) -> {
            var redeemed = Optional.ofNullable(redemptions.byCorporation().get(id))
                    .map(r -> holding.toBuilder().redemption(r).build())
                    .orElse(holding);
            return Optional.ofNullable(redemptions.ways().get(owner))
                    .map(redeemed::withWay)
                    .orElse(redeemed);
        }));
        TablesUsed tables = winding.tables();
        if (requested.isEmpty()) {
            return Result.builder()
                    .shares(Map.of())
                    .familyShares(familyShares(winding, otherHolders, Set.of()))
                    .tables(tables)
                    .inKindToHolders(Set.of())
                    .estatesPolicies(Map.of())
                    .build();
        }
        var scope = WindUpScope.builder()
                .standing(standing)
                .corporations(corporations)
                .winding(winding)
                .atDeath(asStood)
                .requested(requested)
                .otherHolders(otherHolders)
                .build();
        if (lastDeath && pipeline != null) {
            attachPipeline(scope, kept, pipeline);
        }
        var asked = request(
                input,
                scope,
                requested.keySet().stream()
                        .collect(toMap(
                                p -> p,
                                p -> EstateTaxationYears.from(events.getDeath(p))
                                        .holding(windUpDay))));
        var atDeath = answered(asked.request());
        tables = tables.plus(atDeath.engine().tablesUsed());
        var shares = new LinkedHashMap<PersonId, Shares>();
        kept.forEach((person, byCorporation) -> {
            var died = getRequired(atDeath.deceased(), person);
            var way = died.way();
            Money payout = Money.ZERO;
            Money paid = Money.ZERO;
            Money primaryWill = Money.ZERO;
            for (var entry : byCorporation.entrySet()) {
                var corporation = entry.getKey();
                var holding = getRequired(died.holdings(), corporation.getId());
                var redeemed = holding.redemption();
                if (redeemed != null) {
                    // The price paid whole, each holder's part of it passing by their holdings' passesBy.
                    payout = payout.plus(redeemed.price());
                    paid = paid.plus(redeemed.price());
                    primaryWill = primaryWill.plus(primaryWillPart(winding, corporation, entry.getValue(), redeemed));
                    continue;
                }
                payout = payout.plus(holding.payout(way));
                paid = paid.plus(holding.paidToEstate(way));
                if (way == SharesAtDeath.Way.PIPELINE) {
                    // What the pipeline pays the estate for the shares, each holder's part passing by their passesBy.
                    Money toEstate =
                            requireNonNull(holding.pipeline()).payoutToEstate().atLeastZero();
                    for (var holder : entry.getValue()) {
                        primaryWill =
                                primaryWill.plus(winding.valueOf(corporation, holder, PassesBy.PRIMARY_WILL, toEstate));
                    }
                } else {
                    // The route taken's whole wind-up, each holder's part of it passing by their holdings' passesBy.
                    var windUp = getRequired(atDeath.corporations(), corporation.getId())
                            .getWindUp();
                    for (var holder : entry.getValue()) {
                        primaryWill =
                                primaryWill.plus(winding.valueOf(corporation, holder, PassesBy.PRIMARY_WILL, windUp));
                    }
                }
            }
            shares.put(person, shares(died, way, payout, primaryWill, paid));
        });
        // The family's shares of the corporations asked about: what the calculator pays them, the wind-up the
        // deceased's
        // ways make (the 50% solution's for every share of the class, s. 84(2)) less the refund kept.
        var askedAbout = new HashSet<CorporationId>();
        asked.request().getCorporations().forEach(c -> askedAbout.add(c.getId()));
        Money familyShares = familyShares(winding, otherHolders, askedAbout);
        for (int i = 0; i < asked.others().size(); i++) {
            if (asked.others().get(i).family()) {
                familyShares =
                        familyShares.plus(atDeath.otherHoldings().get(i).paid().paidOut());
            }
        }
        return Result.builder()
                .shares(shares)
                .familyShares(familyShares)
                .inKindToHolders(inKindToHolders(atDeath.corporations(), atDeath.deceased(), requested))
                .estatesPolicies(Map.of())
                .tables(tables)
                .request(asked.request())
                .answer(atDeath)
                .finalReturns(atDeath.finalReturns())
                .unsettled(
                        atDeath.warnings().stream().filter(Solver::isNotSettled).toList())
                .build();
    }

    /**
     * The part of a redemption's price passing by the primary will: each holder's part of it by their holdings' value
     * under the primary will against their whole value.
     */
    private static Money primaryWillPart(
            ShareValues winding, Corporation corporation, Set<PartyId> holders, SharesAtDeath.Redeemed redeemed) {
        Money whole = Money.ZERO;
        Money primary = Money.ZERO;
        for (var holder : holders) {
            whole = whole.plus(winding.valueOf(corporation, holder));
            primary = primary.plus(winding.valueOf(corporation, holder, PassesBy.PRIMARY_WILL));
        }
        return whole.isPositive() ? redeemed.price().times(Ratio.of(primary, whole)) : redeemed.price();
    }

    /**
     * A redemption of an earlier estate's shares the calculator refuses on the run's figures (its corporations statute
     * forbidding the payment under its corporations statute): the plan's error, the corporation named, the law leaving the
     * estate no other way out here.
     */
    public static final class RedemptionRefused extends RuntimeException {

        /** By corporation, why. */
        private final Map<CorporationId, String> reasons;

        RedemptionRefused(Map<CorporationId, String> reasons) {
            super("Redemption refused: " + reasons);
            this.reasons = Map.copyOf(reasons);
        }

        public Map<CorporationId, String> reasons() {
            return reasons;
        }
    }

    /** {@link #answer}, a refusal of a holding's redemption thrown as {@link RedemptionRefused}. */
    private SharesAtDeath answered(SharesAtDeathRequest request) {
        try {
            return answer(request);
        } catch (InvalidRequestException e) {
            var reasons = new LinkedHashMap<CorporationId, String>();
            var holdings = request.getHoldings();
            for (var error : e.getErrors()) {
                var matcher = REDEMPTION_FIELD.matcher(error.field());
                if (matcher.matches()) {
                    int i = Integer.parseInt(matcher.group(1));
                    if (i < holdings.size()) {
                        reasons.merge(holdings.get(i).getCorporationId(), error.message(), (a, b) -> a + "; " + b);
                    }
                }
            }
            if (reasons.isEmpty()) {
                throw e;
            }
            throw new RedemptionRefused(reasons);
        }
    }

    private static final Pattern REDEMPTION_FIELD = Pattern.compile("holdings\\[(\\d+)]\\.redemption(\\..*)?");

    /** The calculator's answer to {@code request}: one worked out before for an equal request, else calculated. */
    private SharesAtDeath answer(SharesAtDeathRequest request) {
        for (var result : before) {
            var answer = result.answer();
            if (answer != null && Objects.equals(request, result.request())) {
                return answer;
            }
        }
        return sharesAtDeath.calculate(request);
    }

    @Builder(toBuilder = true)
    private record WindUpScope(
            @SharedMutable("transient read-once parameter record")
            List<Corporation> standing,

            @SharedMutable("transient read-once parameter record")
            List<Corporation> corporations,

            ShareValues winding,
            @Nullable ShareValues atDeath,

            @SharedMutable("transient read-once parameter record")
            Map<PersonId, Map<CorporationId, SharesAtDeathCalculator.Holding>> requested,

            @SharedMutable("transient read-once parameter record")
            Map<Corporation, List<OtherHolder>> otherHolders) {

        WindUpScope {
            requireNonNull(standing);
            requireNonNull(corporations);
            requireNonNull(winding);
            requireNonNull(requested);
            requireNonNull(otherHolders);
        }
    }

    private static void attachPipeline(
            WindUpScope scope, Map<PersonId, Map<Corporation, Set<PartyId>>> kept, PipelinePlan pipeline) {
        var requested = scope.requested();
        var otherHolders = scope.otherHolders();
        var standing = scope.standing();
        var corporations = scope.corporations();
        var winding = scope.winding();
        var otherHolderCorps = new HashSet<CorporationId>();
        otherHolders.forEach((corp, list) -> {
            if (!list.isEmpty()) {
                otherHolderCorps.add(corp.getId());
            }
        });
        var takenIds = new HashSet<CorporationId>();
        standing.forEach(c -> takenIds.add(c.getId()));
        corporations.forEach(c -> takenIds.add(c.getId()));
        for (var entry : requested.entrySet()) {
            PersonId person = entry.getKey();
            for (var corpId : entry.getValue().keySet()) {
                boolean coHeld = otherHolderCorps.contains(corpId)
                        || requested.entrySet().stream()
                                .anyMatch(other -> !other.getKey().equals(person)
                                        && other.getValue().containsKey(corpId));
                if (coHeld) {
                    throw new InvalidRequestException(List.of(ValidationError.of(
                            "pipeline",
                            "must have every corporation held wholly by one deceased taxpayer at the last death")));
                }
            }
        }
        for (var entry : requested.entrySet()) {
            PersonId person = entry.getKey();
            var byHolding = entry.getValue();
            var byCorp = getRequired(kept, person);
            var weights = new LinkedHashMap<CorporationId, WorkingMoney>();
            byCorp.forEach((corp, holders) -> {
                Money value =
                        holders.stream().map(h -> winding.valueOf(corp, h)).collect(Money.summing());
                weights.put(corp.getId(), value.toWorking());
            });
            Map<CorporationId, Money> costsByCorp;
            if (byHolding.size() == 1 || pipeline.outlaysAndExpenses().isZero()) {
                costsByCorp = new LinkedHashMap<>();
                var first = byHolding.keySet().iterator().next();
                byHolding
                        .keySet()
                        .forEach(id ->
                                costsByCorp.put(id, id.equals(first) ? pipeline.outlaysAndExpenses() : Money.ZERO));
            } else if (weights.values().stream().anyMatch(WorkingMoney::isPositive)) {
                costsByCorp = pipeline.outlaysAndExpenses().sharedAmongByFigures(weights);
            } else {
                costsByCorp = new LinkedHashMap<>();
                var first = byHolding.keySet().iterator().next();
                byHolding
                        .keySet()
                        .forEach(id ->
                                costsByCorp.put(id, id.equals(first) ? pipeline.outlaysAndExpenses() : Money.ZERO));
            }
            byHolding.replaceAll((corpId, holding) -> {
                CorporationId purchaserId = uniquePurchaserId(corpId, takenIds);
                takenIds.add(purchaserId);
                return holding.withPipeline(SharesAtDeathCalculator.Holding.Pipeline.builder()
                        .purchaserCorporationId(purchaserId)
                        .distributedOnWindingUp(pipeline.distributedOnWindingUp())
                        .outlaysAndExpenses(getRequired(costsByCorp, corpId))
                        .build());
            });
        }
    }

    private static CorporationId uniquePurchaserId(CorporationId corpId, Set<CorporationId> taken) {
        CorporationId base = CorporationId.of(corpId.value() + "-pipeline");
        if (!taken.contains(base)) {
            return base;
        }
        int suffix = 2;
        while (true) {
            CorporationId candidate = CorporationId.of(corpId.value() + "-pipeline-" + suffix++);
            if (!taken.contains(candidate)) {
                return candidate;
            }
        }
    }

    /**
     * Each corporation of the wind-ups the way taken whose policies reach the holders in kind (Result): one with no
     * parent winding up to its holders (s. 84(2)), or one distributing its property to a parent that reaches them (the
     * route chosen, SharesAtDeathCalculator.ROUTE_ELECTION, or a holding's pipeline route into NewCo).
     */
    private static Set<CorporationId> inKindToHolders(
            Map<CorporationId, CorporateTax> wound,
            Map<PersonId, SharesAtDeath.Deceased> deceased,
            Map<PersonId, Map<CorporationId, SharesAtDeathCalculator.Holding>> requested) {
        var pipelineInKind = new HashSet<CorporationId>();
        deceased.forEach((person, d) -> {
            if (d.way() != SharesAtDeath.Way.PIPELINE) {
                return;
            }
            var reqHoldings = getRequired(requested, person);
            d.holdings().forEach((corpId, h) -> {
                var reqPipe = getRequired(reqHoldings, corpId).findPipeline().orElse(null);
                boolean inKind = reqPipe != null
                        && reqPipe.findPropertyDistributed()
                                .or(() -> pipelineRouteElected(h.pipeline()))
                                .orElse(false);
                if (inKind) {
                    pipelineInKind.add(corpId);
                }
            });
        });
        var reached = new HashSet<CorporationId>();
        wound.keySet().forEach(id -> {
            if (reaches(id, wound, pipelineInKind)) {
                reached.add(id);
            }
        });
        return reached;
    }

    private static Optional<Boolean> pipelineRouteElected(SharesAtDeath.Holding.@Nullable Pipeline pipeline) {
        if (pipeline == null) {
            return Optional.empty();
        }
        return pipeline.elections().stream()
                .filter(e -> e.election().equals(SharesAtDeathCalculator.ROUTE_ELECTION))
                .map(e -> Boolean.valueOf("true".equals(e.option())))
                .findFirst();
    }

    private static boolean reaches(
            CorporationId id, Map<CorporationId, CorporateTax> wound, Set<CorporationId> pipelineInKind) {
        var tax = wound.get(id);
        if (tax == null) {
            return false;
        }
        var parent = tax.getWindUp().parentId();
        if (parent == null) {
            return true;
        }
        boolean inKind = pipelineInKind.contains(id)
                || tax.elections().stream()
                        .anyMatch(e -> e.election().equals(SharesAtDeathCalculator.ROUTE_ELECTION)
                                && "true".equals(e.option()));
        return inKind && reaches(parent, wound, pipelineInKind);
    }

    /**
     * What the dependants' shares get of the wind-ups of their corporations not {@code
     * asked} about.
     */
    private static Money familyShares(
            ShareValues winding, Map<Corporation, List<OtherHolder>> holders, Set<CorporationId> asked) {
        Money family = Money.ZERO;
        for (var entry : holders.entrySet()) {
            var corporation = entry.getKey();
            if (asked.contains(corporation.getId())) {
                continue;
            }
            for (var other : entry.getValue()) {
                if (other.family()) {
                    family = family.plus(winding.valueOf(corporation, other.holder()));
                }
            }
        }
        return family;
    }

    /** A corporation holding a redeeming one's shares, as a holder outside the request. */
    private static WindUpYear.OtherShareholder outside(WindUpYear.Shareholder holder) {
        return WindUpYear.OtherShareholder.builder()
                .holderId(holder.getCorporationId())
                .kind(WindUpYear.HolderKind.CORPORATION)
                .holdings(holder.getHoldings().stream()
                        .map(h -> WindUpYear.SharesOfAClass.builder()
                                .shareClassId(h.getShareClassId())
                                .shares(h.getShares())
                                .build())
                        .toList())
                .build();
    }

    /**
     * The years of the corporations whose shares are held, and those they hold or are held by, route-free: the
     * corporations' groups from the plan's order. A corporation redeeming an estate's shares pays its other holders
     * nothing (s. 84(3) reaches the estate's shares alone), so one holding it isn't among them for it.
     */
    private static Map<CorporationId, CorporateTaxYear> routeFreeYears(
            List<Corporation> corporations, ShareValues winding, Set<CorporationId> held, Set<CorporationId> redeemed) {
        return yearsOf(corporations, held, redeemed, winding::routeFreeGroup);
    }

    private static Map<CorporationId, CorporateTaxYear> yearsOf(
            List<Corporation> corporations,
            Set<CorporationId> held,
            Set<CorporationId> redeemed,
            Function<Corporation, Map<CorporationId, CorporateTaxYear>> group) {
        var years = new LinkedHashMap<CorporationId, CorporateTaxYear>();
        boolean added = true;
        while (added) {
            added = false;
            for (var corporation : corporations) {
                // A corporation holding one in the request it winds up: its Part IV and its holders' dividends follow.
                boolean holding = corporations.stream()
                        .filter(c -> years.containsKey(c.getId()) && !redeemed.contains(c.getId()))
                        .anyMatch(c -> c.getShareholders().stream()
                                .anyMatch(h -> h.getHolderId().equals(corporation.getId())));
                if ((held.contains(corporation.getId()) || holding) && !years.containsKey(corporation.getId())) {
                    group.apply(corporation).forEach(years::putIfAbsent);
                    added = true;
                }
            }
        }
        return years;
    }

    /**
     * The request, and the other holders it sends, in its order.
     */
    @Builder(toBuilder = true)
    private record Asked(SharesAtDeathRequest request, List<OtherHolder> others) {

        Asked {
            requireNonNull(request);
            others = List.copyOf(others);
        }
    }

    /**
     * The year's deaths' shares as the shares at death calculator takes them: their corporations' groups as wound up in
     * the estate's first taxation year, with the corporations holding them (a holder corporation's Part
     * IV tax is its share of what they pay, s. 186(1)(b)) and every other holder of each, and the household's final
     * returns without the shares.
     */
    private Asked request(Inputs input, WindUpScope scope, Map<PersonId, LocalDate> estateYearEnds) {
        var corporations = scope.corporations();
        var winding = scope.winding();
        var atDeath = scope.atDeath();
        var standing = scope.standing();
        var holdings = scope.requested();
        var otherHolders = scope.otherHolders();
        var policies = input.policies();
        var year = input.year();
        var householdTax = input.householdTax();
        var accounts = input.accounts();
        var returnAmounts = input.returnAmounts();
        var inflation = input.inflation();
        var estatesFirstYears = input.estatesFirstYears();
        var held = new HashSet<CorporationId>();
        holdings.values().forEach(byCorporation -> held.addAll(byCorporation.keySet()));
        var redeemed = new HashSet<CorporationId>();
        holdings.values()
                .forEach(byCorporation -> byCorporation.forEach((id, holding) -> {
                    if (holding.isRedeemed()) {
                        redeemed.add(id);
                    }
                }));
        var years = routeFreeYears(corporations, winding, held, redeemed);
        // A corporation redeeming the estate's shares pays its holders nothing and isn't wound up: a corporation
        // holding it is a holder outside the request, as a person is.
        years.replaceAll((id, y) -> redeemed.contains(id)
                ? y.findWindUp()
                        .map(w -> y.withWindUp(w.withShareholders(List.of())
                                .withOtherShareholders(Stream.concat(
                                                w.getOtherShareholders().stream(),
                                                w.getShareholders().stream().map(SharesAtLastDeath::outside))
                                        .toList())))
                        .orElse(y)
                : y);
        // Each subsidiary that could distribute its property, in the plan's order, its route the calculator's to
        // choose; the calculator writes the payout shares and the other subsidiaries wind up not in kind.
        var routes = winding.distributable().stream()
                .filter(subsidiary -> years.values().stream()
                        .flatMap(c -> c.getWindUp().getSubsidiaries().stream())
                        .anyMatch(entry -> entry.getCorporationId().equals(subsidiary)))
                .map(subsidiary -> SharesAtDeathCalculator.SubsidiaryWoundUp.builder()
                        .corporationId(subsidiary)
                        .build())
                .toList();
        var preceding = winding.precedingYears();
        var request = SharesAtDeathRequests.builder();
        var fixedClaims = new ArrayList<SharesAtDeathCalculator.FixedClaim>();
        var otherHoldings = new ArrayList<SharesAtDeathCalculator.OtherHolding>();
        var sent = new ArrayList<OtherHolder>();
        for (var corporation : corporations) {
            if (!years.containsKey(corporation.getId())) {
                continue;
            }
            fixedClaims.addAll(winding.fixedClaims(corporation));
            for (var other : otherHolders.getOrDefault(corporation, List.of())) {
                var holder = other.holder().findCorporation().filter(years::containsKey);
                otherHoldings.add(winding.otherHolding(corporation, other.holder(), holder.orElse(null))
                        .withFamily(other.family()));
                sent.add(other);
            }
        }
        var allHoldings = new ArrayList<SharesAtDeathCalculator.Holding>();
        holdings.values().forEach(byCorporation -> allHoldings.addAll(byCorporation.values()));
        var estates = new ArrayList<SharesAtDeathCalculator.Estate>(holdings.size());
        holdings.keySet()
                .forEach(deceased -> estates.add(estatesFirstYears
                        .getOrDefault(
                                deceased,
                                SharesAtDeathCalculator.Estate.builder()
                                        .deceasedId(deceased)
                                        .build())
                        .withTaxYearEnd(getRequired(estateYearEnds, deceased))));
        request.fixedClaims(fixedClaims)
                .otherHoldings(otherHoldings)
                .holdings(allHoldings)
                .estates(estates);
        var stood = atDeath == null ? null : atDeath(atDeath, standing, corporations, years.keySet());
        // A policy of a corporation the estate's wind-up leaves out (one closing on the deaths' day) is valued with it
        // as it stood (s. 70(5.3)).
        var valued = new HashSet<>(years.keySet());
        if (stood != null) {
            stood.getCorporations().forEach(c -> valued.add(c.getId()));
        }
        return Asked.builder()
                .request(withFairMarketValues(request.year(year)
                        .windUpYear(winding.windUpYear())
                        .inflationRate(inflation.rate())
                        .prices(inflation.findRate().isPresent() ? null : InflationIndexRequest.of(inflation))
                        .lawChanges(lawChanges)
                        .policy(policy)
                        .finalReturns(householdTax.request(
                                year, returnAmounts, accounts.step6(), accounts.workersBenefitAdvances()))
                        .corporations(List.copyOf(years.values()))
                        .subsidiariesWoundUp(routes)
                        .precedingYears(preceding)
                        .outsideAssociates(winding.outsideAssociates(years.values()))
                        .atDeath(stood)
                        .lifeInsurancePolicies(policies.stream()
                                .filter(p -> valued.contains(p.getCorporationId()))
                                .toList())
                        .build()))
                .others(sent)
                .build();
    }

    /**
     * The request with each policy's fair market value kept only where its value takes it: in force immediately
     * before the death of one of its holdings' deceased s. 70(5.3) doesn't reach it for (s. 70(5)(a)); and its adjusted
     * cost basis only where it's in force immediately before one of their deaths, the value's wind-up distributing it
     * (s. 148(7)), not on one paid out before each of them.
     */
    static SharesAtDeathRequest withFairMarketValues(SharesAtDeathRequest request) {
        return request.withLifeInsurancePolicies(request.getLifeInsurancePolicies().stream()
                .map(p -> request.valuesAtFairMarketValue(p) ? p : p.withFairMarketValue(null))
                .map(p -> request.inForceAtAHoldingsDeath(p) ? p : p.withAdjustedCostBasis(null))
                .toList());
    }

    /**
     * The request's corporations as they stood at the year end before the wind-up's run, wound up the day after, with
     * the years their losses carry back to and their outside associates then: what the calculator values the shares
     * immediately before the death from (atDeath), the year's proceeds and their CDA credit in them. With one closing
     * on the deaths' day, their year of the deaths as it stood at its end, wound up then, the closing one among them,
     * listed as its parent's subsidiary (closed between the death and the estate's wind-up, wound up into its parent
     * under s. 88(1) once, for the value).
     */
    static SharesAtDeathCalculator.AtDeath atDeath(
            ShareValues values, List<Corporation> standing, List<Corporation> woundUp, Set<CorporationId> requested) {
        // Each as it stood at the deaths, with who held it then: one closing that day held what it distributes.
        var years = new LinkedHashMap<CorporationId, CorporateTaxYear>();
        standing.stream()
                .filter(c -> requested.contains(c.getId()))
                .forEach(c -> values.routeFreeGroup(c).forEach(years::putIfAbsent));
        var estates = woundUp.stream().map(Corporation::getId).collect(toSet());
        var asked = Stream.concat(
                        standing.stream()
                                .map(Corporation::getId)
                                .filter(id -> !estates.contains(id) && years.containsKey(id)),
                        requested.stream())
                .map(id -> getRequired(years, id))
                .toList();
        return SharesAtDeathCalculator.AtDeath.builder()
                .windUpYear(values.windUpYear())
                .corporations(asked)
                .precedingYears(values.precedingYears())
                .outsideAssociates(values.outsideAssociates(asked))
                .build();
    }

    /**
     * A deceased's shares the way taken: their final returns' tax the calculator's, shared with another death in the
     * year. Their value is what the wind-ups pay them the way taken before the refund kept ({@code payout}), and
     * {@code paid} what they pay once it settles (s. 129(1)(a)), the calculator's.
     */
    private static Shares shares(
            SharesAtDeath.Deceased deceased, SharesAtDeath.Way way, Money payout, Money primaryWill, Money paid) {
        var outcome = deceased.outcome(way);
        Money estateTax = outcome.estateTax();
        return Shares.builder()
                .value(payout)
                .gain(deceased.capitalGain())
                .capitalLossesTransferred(outcome.capitalLossesTransferred())
                .finalReturnTax(deceased.finalReturnTax())
                .estateTax(estateTax)
                .way(way)
                .primaryWill(primaryWill)
                .paid(paid)
                .estateReturn(deceased.estateReturn().tax())
                .build();
    }

    /**
     * The deceased's dividends {@code received} on a corporation's shares as s. 112(3)(a) counts them at the death:
     * a redemption's own s. 84(3) dividend off the day's as received ({@link DividendsOnClasses#lessRedemptions}), then
     * what s. 112(3.01) leaves out of what's left, as a closing takes them (PersonsDividendsOnShares.onClasses).
     */
    static List<DividendReceived> counted(
            List<DividendReceived> received,
            @Nullable ClosingFreezeClasses freeze,
            PersonsExcludedDividends excluded,
            LocalDate death) {
        return DividendsOnClasses.lessRedemptions(received, freeze).stream()
                .map(r -> r.toBuilder()
                        .dividends(excluded.counted(r.personId(), r.date(), r.dividends(), death))
                        .build())
                .toList();
    }

    /**
     * {@code holding} with the dividends {@code deceased} received on its shares, which s. 112(3)(a) takes off their
     * loss on them at the death (s. 70(5)): those on their own shares before the plan (Corporation.Holding's, without
     * those s. 112(3.01) leaves out), and the plan's through the death (without them too). Only what they received
     * themselves: shares inherited count the plan's from the day they were theirs, not what the one they were inherited
     * from received. Each is on the classes they hold at the death as a closing places them (DividendsOnClasses): with
     * a freeze in effect ({@code frozen}), its classes as they stand that day, a redemption's own s. 84(3) dividend on
     * none of them, and those on the shares it exchanged for the frozen ones the frozen shares' too, no more than
     * those shares' cost (s. 112(7)); before the plan, a frozen share's on the frozen shares, as a closing takes them
     * (CorporateHolders). A fixed claim share's class has those received on it; the rest are the residual shares'.
     * Holding no class as entered, every one is the holding's.
     */
    private static SharesAtDeathCalculator.Holding withDividendsReceived(
            SharesAtDeathCalculator.Holding holding,
            Corporation corporation,
            PersonId deceased,
            @Nullable FrozenShares frozen,
            LifeEvents events,
            ReceivedOnShares receivedOnShares) {
        var placed = received(corporation, deceased, frozen, events, receivedOnShares);
        if (placed.held().isEmpty()) {
            Dividends all = placed.all();
            return all.total().isZero()
                    ? holding
                    : holding.toBuilder()
                            .capitalDividendsReceived(all.capital())
                            .taxableDividendsReceived(all.taxable())
                            .build();
        }
        var own = placed.own();
        var carried = placed.carried();
        var held = placed.held();
        var freeze = placed.freeze();
        Dividends all = placed.all();
        if (all.total().isZero()) {
            return holding;
        }
        var byClaim = new HashMap<String, ShareClassId>();
        held.forEach(k -> byClaim.put(ShareValues.claim(corporation, k), k));
        var exchange = freeze == null ? null : freeze.exchanged().get(deceased);
        var fixedClaimShares = new ArrayList<SharesAtDeathCalculator.FixedClaimShare>(
                holding.getFixedClaimShares().size());
        holding.getFixedClaimShares().forEach(share -> {
            var k = byClaim.get(share.getClaimId());
            if (k == null) {
                fixedClaimShares.add(share);
                return;
            }
            var on = own.getOrDefault(k, Dividends.NONE);
            var old = carried.getOrDefault(k, Dividends.NONE);
            var with = share.toBuilder().capitalDividendsReceived(on.capital()).taxableDividendsReceived(on.taxable());
            if (old.total().isPositive()) {
                with.oldShareCapitalDividendsReceived(old.capital())
                        .oldShareTaxableDividendsReceived(old.taxable())
                        .oldShareAdjustedCostBase(requireNonNull(exchange).oldCost());
            }
            fixedClaimShares.add(with.build());
        });
        return holding.toBuilder()
                .capitalDividendsReceived(all.capital())
                .taxableDividendsReceived(all.taxable())
                .fixedClaimShares(fixedClaimShares)
                .build();
    }

    /**
     * The dividends {@code deceased} received on a corporation's shares through their death, placed on the classes they
     * hold at it (withDividendsReceived): by class, those on the class's own shares and those carried from shares a
     * freeze exchanged for them; holding no class as entered, every one in {@code all} alone.
     */
    static Received received(
            Corporation corporation,
            PersonId deceased,
            @Nullable FrozenShares frozen,
            LifeEvents events,
            ReceivedOnShares receivedOnShares) {
        LocalDate death = events.getDeath(deceased);
        var entered = receivedOnShares.entered(corporation.getId());
        var freeze = frozen == null || frozen.year().isAfter(Year.from(death))
                ? null
                : ShareValues.closingFreezeClasses(entered, frozen, receivedOnShares.shareholders(), events, death);
        var excluded = receivedOnShares.excluded(corporation.getId());
        var received = counted(
                receivedOnShares.received().getOrDefault(corporation.getId(), List.of()).stream()
                        .filter(r -> r.personId().equals(deceased))
                        .toList(),
                freeze,
                excluded,
                death);
        boolean excludedBefore = excluded.leftOutBefore(deceased, death);
        var held = classesHeld(corporation, deceased, events, freeze);
        if (held.isEmpty()) {
            return Received.builder()
                    .held(held)
                    .own(Map.of())
                    .carried(Map.of())
                    .freeze(freeze)
                    .all(received.stream().map(DividendReceived::dividends).reduce(Dividends.NONE, Dividends::plus))
                    .build();
        }
        var placed = new DividendsOnClasses(entered, receivedOnShares.shareholders(), events)
                .placed(received, Map.of(deceased, held), freeze);
        var own = new LinkedHashMap<>(placed.byClass().getOrDefault(deceased, Map.of()));
        var carried = new LinkedHashMap<>(placed.carried().getOrDefault(deceased, Map.of()));
        LocalDate beforeTheFreeze = freeze == null ? null : freeze.frozenOn().minusDays(1);
        for (var shareholder : corporation.getShareholders()) {
            if (shareholder.getHolderId().findPerson().filter(deceased::equals).isEmpty()) {
                continue;
            }
            for (var h : shareholder.getHoldings()) {
                var before = Dividends.builder()
                        .capital(excludedBefore ? Money.ZERO : h.getCapitalDividendsReceivedBefore())
                        .eligible(Money.ZERO)
                        .nonEligible(h.getTaxableDividendsReceivedBefore())
                        .build();
                if (freeze == null) {
                    own.merge(h.getShareClassId(), before, Dividends::plus);
                    continue;
                }
                for (var r :
                        freeze.received(deceased, h.getShareClassId(), requireNonNull(beforeTheFreeze), true, before)) {
                    (r.carried() ? carried : own).merge(r.shareClassId(), r.dividends(), Dividends::plus);
                }
            }
        }
        own.keySet().retainAll(held);
        carried.keySet().retainAll(held);
        return Received.builder()
                .held(held)
                .own(own)
                .carried(carried)
                .freeze(freeze)
                .all(Stream.concat(own.values().stream(), carried.values().stream())
                        .reduce(Dividends.NONE, Dividends::plus))
                .build();
    }

    /**
     * A deceased's dividends received on a corporation's shares (received): the classes they hold at the death, by
     * class those on its own shares and those carried from shares a freeze exchanged for them, and all of them.
     */
    @Builder(toBuilder = true)
    record Received(
            Set<ShareClassId> held,
            Map<ShareClassId, Dividends> own,
            Map<ShareClassId, Dividends> carried,
            @Nullable ClosingFreezeClasses freeze,
            Dividends all) {

        Received {
            held = Collections.unmodifiableSet(new LinkedHashSet<>(held));
            own = Collections.unmodifiableMap(new LinkedHashMap<>(own));
            carried = Collections.unmodifiableMap(new LinkedHashMap<>(carried));
            requireNonNull(all);
        }

        /** What was received on the class's shares, its own and carried; holding no class as entered, all of them. */
        Dividends on(ShareClassId shareClass) {
            if (held.isEmpty()) {
                return all;
            }
            return own.getOrDefault(shareClass, Dividends.NONE).plus(carried.getOrDefault(shareClass, Dividends.NONE));
        }
    }

    /**
     * The classes the deceased holds at the death: with a freeze in effect, its wind-up's as they stand that day (an
     * earlier death's shares inherited among them, ShareValues.closingFreezeClasses); else those of the holdings
     * entered, theirs and those they inherited.
     */
    private static Set<ShareClassId> classesHeld(
            Corporation corporation, PersonId deceased, LifeEvents events, @Nullable ClosingFreezeClasses freeze) {
        var held = new LinkedHashSet<ShareClassId>();
        if (freeze != null) {
            freeze.otherShareholders().stream()
                    .filter(h -> h.getHolderId().equals(deceased))
                    .flatMap(h -> h.getHoldings().stream())
                    .filter(x -> x.getShares().signum() > 0)
                    .forEach(x -> held.add(x.getShareClassId()));
            return held;
        }
        Year year = Year.from(events.getDeath(deceased));
        for (var h : corporation.getShareholders()) {
            // A dependant, who has no death in the plan, holds their own.
            var holder = h.getHolderId()
                    .findPerson()
                    .filter(p -> events.findDeath(p).isPresent())
                    .map(p -> InheritedShares.holderIn(events, p, year));
            if (holder.filter(deceased::equals).isPresent()) {
                h.getHoldings().stream()
                        .filter(x -> x.getShares().signum() > 0)
                        .forEach(x -> held.add(x.getShareClassId()));
            }
        }
        return held;
    }

    /**
     * One holder's two holdings of one corporation (an heir's own shares and those inherited) as one: their payout
     * shares, fixed claims' shares, cost bases, values and paid-up capital added up, each fixed claim's class kept
     * apart (the calculator works the stop-loss rule class by class, s. 112(3.2)).
     */
    private static SharesAtDeathCalculator.Holding merged(
            SharesAtDeathCalculator.Holding one, SharesAtDeathCalculator.Holding other) {
        // One class's shares of the two are identical properties, their cost and paid-up capital added (s. 47(1)).
        var claims = new LinkedHashMap<String, SharesAtDeathCalculator.FixedClaimShare>();
        for (var share : one.getFixedClaimShares()) {
            claims.merge(share.getClaimId(), share, SharesAtLastDeath::merged);
        }
        for (var share : other.getFixedClaimShares()) {
            claims.merge(share.getClaimId(), share, SharesAtLastDeath::merged);
        }
        var windUpHolderIds = new ArrayList<PartyId>(
                one.getWindUpHolderIds().size() + other.getWindUpHolderIds().size());
        windUpHolderIds.addAll(one.getWindUpHolderIds());
        windUpHolderIds.addAll(other.getWindUpHolderIds());
        var merged = one.toBuilder()
                .windUpHolderIds(windUpHolderIds)
                .sharesAdjustedCostBase(one.getSharesAdjustedCostBase().plus(other.getSharesAdjustedCostBase()))
                // Left out where the wind-up's classes give it (the calculator's).
                .sharesPaidUpCapital(sum(
                        one.findSharesPaidUpCapital().orElse(null),
                        other.findSharesPaidUpCapital().orElse(null)))
                .fixedClaimShares(List.copyOf(claims.values()));
        if (one.findShares().isPresent()
                && other.findShares().isPresent()
                && one.findIssuedShares()
                                .orElseThrow()
                                .compareTo(other.findIssuedShares().orElseThrow())
                        == 0) {
            merged.payoutShare(null)
                    .shares(one.findShares()
                            .orElseThrow()
                            .add(other.findShares().orElseThrow()))
                    .issuedShares(one.findIssuedShares().orElseThrow());
        } else {
            merged.shares(null)
                    .issuedShares(null)
                    .payoutShare(one.getPayoutShare().plus(other.getPayoutShare()));
        }
        return merged.build();
    }

    private static SharesAtDeathCalculator.FixedClaimShare merged(
            SharesAtDeathCalculator.FixedClaimShare one, SharesAtDeathCalculator.FixedClaimShare other) {
        var merged = one.toBuilder()
                .sharesAdjustedCostBase(one.findSharesAdjustedCostBase()
                        .orElse(Money.ZERO)
                        .plus(other.findSharesAdjustedCostBase().orElse(Money.ZERO)))
                .sharesPaidUpCapital(sum(
                        one.findSharesPaidUpCapital().orElse(null),
                        other.findSharesPaidUpCapital().orElse(null)));
        if (one.findShares().isPresent()
                && other.findShares().isPresent()
                && one.findIssuedShares()
                                .orElseThrow()
                                .compareTo(other.findIssuedShares().orElseThrow())
                        == 0) {
            merged.share(null)
                    .shares(one.findShares()
                            .orElseThrow()
                            .add(other.findShares().orElseThrow()))
                    .issuedShares(one.findIssuedShares().orElseThrow());
        } else if (one.findShare().isPresent() || one.findShares().isPresent()) {
            merged.shares(null).issuedShares(null).share(one.getShare().plus(other.getShare()));
        }
        return merged.build();
    }

    /** Two figures added; neither given (the wind-up's classes giving it), none. */
    private static @Nullable Money sum(@Nullable Money one, @Nullable Money other) {
        if (one == null || other == null) {
            return one == null ? other : one;
        }
        return one.plus(other);
    }

    /**
     * Another holder of a corporation at the death: not the deceased.
     *
     * @param family whether they're a dependant's or a trust's at the last death (familyShares)
     */
    @Builder(toBuilder = true)
    private record OtherHolder(PartyId holder, boolean family) {

        OtherHolder {
            requireNonNull(holder);
        }
    }

    /** With each person's gain on shares (Schedule 3 line 13200) added. */
    public static Map<PersonId, ReturnAmounts> withSharesGains(
            Map<PersonId, ReturnAmounts> incomes, Map<PersonId, Money> gains) {
        var withGains = new LinkedHashMap<>(incomes);
        gains.forEach((person, gain) -> withGains.put(person, withGain(withGains, person, gain)));
        return withGains;
    }

    /** With each person's real estate gain at the death (Schedule 3 line 13800). */
    public static Map<PersonId, ReturnAmounts> withRealEstateGains(
            Map<PersonId, ReturnAmounts> incomes, Map<PersonId, Money> gains) {
        var withGains = new LinkedHashMap<>(incomes);
        gains.forEach((person, gain) -> {
            var own = withGains.getOrDefault(person, ReturnAmounts.NONE);
            withGains.put(
                    person,
                    own.withLines(own.lines().toBuilder()
                            .realEstateGainOrLoss(
                                    own.lines().realEstateGainOrLoss().plus(gain))
                            .build()));
        });
        return withGains;
    }

    private static ReturnAmounts withGain(Map<PersonId, ReturnAmounts> incomes, PersonId person, Money gain) {
        var own = incomes.getOrDefault(person, ReturnAmounts.NONE);
        return own.withLines(own.lines().toBuilder()
                .sharesGainOrLoss(own.lines().sharesGainOrLoss().plus(gain))
                .build());
    }
}
