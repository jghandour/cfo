package com.jagsits.financial.planning.shareholder;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.estate.PassesTo;
import com.jagsits.financial.estate.SharesAtDeath;
import com.jagsits.financial.estate.SharesAtDeathCalculator;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.estate.SharesAtDeathPolicy;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.corporation.projector.WindUpLosses;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.projector.AccountSimulation.AccountsYear;
import com.jagsits.financial.planning.household.projector.ReturnAmounts;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * At a first death whose shares the spouse takes (InheritedShares), what the shares at death calculator makes of them:
 * each class of each corporation the deceased holds a holding passing to the spouse, rolled over at cost (s. 70(6))
 * but the shares the legal representative elects out (s. 70(6.2)), or all of them where the deceased or the spouse
 * isn't resident in Canada immediately before the death, deemed sold at their value (s. 70(5)). The value is the
 * calculator's, from the corporations as they stood at the death's year end (atDeaths); the gain goes on the final
 * return, and what each class costs the spouse is its recipientCost. Asked only where a holding elects or a spouse
 * isn't resident: else the spouse's cost is the deceased's, which is the calculator's recipientCost with nothing
 * deemed sold (s. 70(6)(d)(ii)).
 */
@RequiredArgsConstructor
public final class SharesAtFirstDeath {

    private final CorporateTaxCalculator corporateTax;
    private final SharesAtDeathCalculator sharesAtDeath;
    private final LawChanges lawChanges;
    private final SharesAtDeathPolicy policy;

    /**
     * One first death's shares passing to the spouse.
     *
     * @param death        the day of the death: the spouse holds them at their new cost from the next year, a
     *                     freeze's frozen and new shares from the next day (Shareholders.inherited)
     * @param rows         the calculator's rows, one a class of a corporation, in the request's order
     * @param schedule3    the calculator's totals of the rows on the deceased's final return (T1 Schedule 3 Part 3)
     * @param frozenShares by corporation with a freeze in effect, the shares of the deceased's it froze
     * @param request      the calculator's request; its answer gave the rows
     */
    @Builder(toBuilder = true)
    public record Result(
            PersonId deceased,
            LocalDate death,
            List<SharesAtDeath.RolledOver> rows,
            SharesAtDeath.Schedule3 schedule3,
            Map<CorporationId, BigDecimal> frozenShares,
            TablesUsed tables,
            SharesAtDeathRequest request) {

        public Result {
            requireNonNull(deceased);
            requireNonNull(death);
            rows = List.copyOf(rows);
            requireNonNull(schedule3);
            frozenShares = Map.copyOf(frozenShares);
            requireNonNull(tables);
            requireNonNull(request);
        }

        /** The death's year. */
        public Year died() {
            return Year.from(death);
        }

        /** The gain or loss on the final return (Schedule 3, line 13200): the rows' shares deemed sold at value. */
        public Money gain() {
            return schedule3.sharesGainOrLoss();
        }

        /** What each class of each corporation costs the spouse from the year after the death. */
        public Shareholders.Inherited inherited() {
            var costs = new LinkedHashMap<CorporationId, Map<ShareClassId, Money>>();
            rows.forEach(row -> costs.computeIfAbsent(row.corporationId(), _ -> new LinkedHashMap<>())
                    .put(requireNonNull(row.shareClassId()), row.recipientCost()));
            return Shareholders.Inherited.builder()
                    .death(death)
                    .costs(costs)
                    .frozenShares(frozenShares)
                    .build();
        }
    }

    /** The death's facts: who died, who takes the shares, and each one's residence immediately before it. */
    @Builder(toBuilder = true)
    public record Death(PersonId deceased, PersonId spouse, boolean residentInCanada, boolean spouseResidentInCanada) {

        public Death {
            requireNonNull(deceased);
            requireNonNull(spouse);
        }
    }

    /**
     * Inputs to {@link #of(Inputs)}.
     *
     * @param corporations  the corporations standing at the death, their holders on its day (Shareholders.on)
     * @param frozen        their freezes in effect as they stood immediately before the death (FrozenShares.atDeath)
     * @param year          the death's year as the run closed it, its shares valued as the corporations stood at its
     *                      end (atYearEnd)
     * @param policies      the corporations' policies the value takes at their cash surrender value (s. 70(5.3))
     * @param returnAmounts the year's return amounts without the shares' gain: the household's final returns
     */
    @Builder(toBuilder = true)
    public record Inputs(
            Death death,
            List<Corporation> corporations,
            Map<CorporationId, FrozenShares> frozen,
            LifeEvents events,
            CorporationsYear year,
            List<SharesAtDeathCalculator.LifeInsurancePolicy> policies,
            AccountsYear accounts,
            ReturnsTax householdTax,
            Map<PersonId, ReturnAmounts> returnAmounts,
            InflationIndex inflation,
            WindUpLosses windUpLosses,
            SharesAtLastDeath.ReceivedOnShares receivedOnShares) {

        public Inputs {
            requireNonNull(death);
            corporations = List.copyOf(corporations);
            frozen = Maps.copyOf(frozen);
            requireNonNull(events);
            requireNonNull(year);
            policies = List.copyOf(policies);
            requireNonNull(accounts);
            requireNonNull(householdTax);
            returnAmounts = Maps.copyOf(returnAmounts);
            requireNonNull(inflation);
            requireNonNull(windUpLosses);
            requireNonNull(receivedOnShares);
        }
    }

    /**
     * The death's shares passing to the spouse, valued from the corporations at the death's year end.
     *
     * @return none where the deceased holds no shares of a corporation standing at the death: nothing passes
     */
    public Optional<Result> of(Inputs input) {
        var death = input.death();
        var corporations = input.corporations();
        var frozen = input.frozen();
        var events = input.events();
        var year = input.year();
        var policies = input.policies();
        var accounts = input.accounts();
        var householdTax = input.householdTax();
        var returnAmounts = input.returnAmounts();
        var inflation = input.inflation();
        var windUpLosses = input.windUpLosses();
        var receivedOnShares = input.receivedOnShares();
        Year died = year.year();
        var values = new ShareValues(
                corporateTax,
                corporations,
                year.atYearEnd(),
                died.plusYears(1),
                frozen,
                lawChanges,
                windUpLosses,
                null,
                Map.of());
        var request = SharesAtDeathRequests.builder();
        var held = new HashSet<CorporationId>();
        var holdings = new ArrayList<SharesAtDeathCalculator.Holding>();
        var otherHoldings = new ArrayList<SharesAtDeathCalculator.OtherHolding>();
        var frozenShares = new LinkedHashMap<CorporationId, BigDecimal>();
        for (var corporation : corporations) {
            var classes = values.classesHeld(corporation, death.deceased());
            if (classes.isEmpty()) {
                continue;
            }
            held.add(corporation.getId());
            var freeze = frozen.get(corporation.getId());
            if (freeze != null) {
                frozenShares.put(
                        corporation.getId(), freeze.frozenShares().getOrDefault(death.deceased(), BigDecimal.ZERO));
            }
            var received = SharesAtLastDeath.received(corporation, death.deceased(), freeze, events, receivedOnShares);
            var exchange = received.freeze() == null
                    ? null
                    : received.freeze().exchanged().get(death.deceased());
            var elected = elected(corporation, freeze, death.deceased());
            for (var k : classes) {
                var on = received.held().isEmpty()
                        ? received.all()
                        : received.own().getOrDefault(k.shareClassId(), Dividends.NONE);
                var old = received.held().isEmpty()
                        ? Dividends.NONE
                        : received.carried().getOrDefault(k.shareClassId(), Dividends.NONE);
                var holding = SharesAtDeathCalculator.Holding.builder()
                        .holderId(death.deceased())
                        .corporationId(corporation.getId())
                        .passesTo(PassesTo.SPOUSE)
                        .shareClassId(k.shareClassId())
                        .shares(k.shares())
                        .issuedShares(k.issuedShares())
                        .sharesAdjustedCostBase(k.adjustedCostBase())
                        .capitalDividendsReceived(on.capital())
                        .taxableDividendsReceived(on.taxable())
                        .subsection70_5ElectedShares(filed(elected.get(k.shareClassId()), k.shares()))
                        .residentInCanadaImmediatelyBeforeDeath(death.residentInCanada())
                        .spouseResidentInCanadaImmediatelyBeforeDeath(death.spouseResidentInCanada());
                if (old.total().isPositive()) {
                    holding.oldShareCapitalDividendsReceived(old.capital())
                            .oldShareTaxableDividendsReceived(old.taxable())
                            .oldShareAdjustedCostBase(requireNonNull(exchange).oldCost());
                }
                holdings.add(holding.build());
            }
            var others = new LinkedHashSet<PartyId>();
            corporation.getShareholders().forEach(h -> others.add(h.getHolderId()));
            if (freeze != null) {
                others.addAll(freeze.newShares().keySet());
            }
            others.remove(death.deceased());
            // First deaths don't wind up the corporation, so the request carries no fixedClaims (they live on
            // deceasedAtDeath); otherHoldings only accounts for the other holders there.
            others.forEach(other -> otherHoldings.add(values.otherHolding(corporation, other, null).toBuilder()
                    .fixedClaimShares(List.of())
                    .build()));
        }
        if (held.isEmpty()) {
            return Optional.empty();
        }
        var stood = SharesAtLastDeath.atDeath(
                values,
                corporations,
                corporations.stream().filter(c -> held.contains(c.getId())).toList(),
                held);
        var asked = SharesAtLastDeath.withFairMarketValues(request.year(died)
                .inflationRate(inflation.rate())
                .prices(inflation.findRate().isPresent() ? null : InflationIndexRequest.of(inflation))
                .lawChanges(lawChanges)
                .policy(policy)
                .finalReturns(
                        householdTax.request(died, returnAmounts, accounts.step6(), accounts.workersBenefitAdvances()))
                .holdings(holdings)
                .otherHoldings(otherHoldings)
                .atDeaths(List.of(stood.withDeceasedId(death.deceased())))
                .lifeInsurancePolicies(policies.stream()
                        .filter(p -> held.contains(p.getCorporationId()))
                        .toList())
                .build());
        var answer = sharesAtDeath.calculate(asked);
        return Optional.of(Result.builder()
                .deceased(death.deceased())
                .death(events.getDeath(death.deceased()))
                .rows(answer.rolledOver().getOrDefault(death.deceased(), List.of()))
                .schedule3(answer.schedule3()
                        .getOrDefault(
                                death.deceased(),
                                SharesAtDeath.Schedule3.builder()
                                        .sharesProceeds(Money.ZERO)
                                        .sharesGainOrLoss(Money.ZERO)
                                        .build()))
                .frozenShares(frozenShares)
                .tables(values.tables().plus(answer.engine().tablesUsed()))
                .request(asked)
                .build());
    }

    /**
     * By class as the wind-up names them, how many of the deceased's shares their holdings elect out of the rollover:
     * one class's are one pool (s. 47(1)), a holding a freeze froze electing of its frozen shares, and the freeze's new
     * shares of theirs.
     */
    private static Map<ShareClassId, BigDecimal> elected(
            Corporation corporation, @Nullable FrozenShares freeze, PersonId deceased) {
        var frozenOf = ShareValues.frozenOf(corporation, freeze);
        var elected = new LinkedHashMap<ShareClassId, BigDecimal>();
        for (var holder : corporation.getShareholders()) {
            if (!holder.getHolderId().equals(deceased)) {
                continue;
            }
            for (var holding : holder.getHoldings()) {
                var k = frozenOf.containsKey(holding) ? ShareValues.FREEZE : holding.getShareClassId();
                holding.findSharesElectedOutOfSpousalRollover().ifPresent(n -> elected.merge(k, n, BigDecimal::add));
            }
        }
        corporation.findFreeze().stream()
                .flatMap(f -> f.getShareholders().stream())
                .filter(n -> n.getHolderId().equals(deceased))
                .forEach(n -> n.findSharesElectedOutOfSpousalRollover()
                        .ifPresent(e -> elected.merge(ShareValues.GROWTH, e, BigDecimal::add)));
        return elected;
    }

    /**
     * The number filed: what the holdings elect, at most the shares held at the death (all of them, a fraction
     * included, where it's at or past them; docs/model/shares-at-death.md); none elected, nil.
     */
    private static BigDecimal filed(@Nullable BigDecimal entered, BigDecimal held) {
        return entered == null ? BigDecimal.ZERO : entered.min(held);
    }
}
