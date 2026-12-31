package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PolicyId;
import com.jagsits.financial.corporate.tax.CarryBack;
import com.jagsits.financial.corporate.tax.CorporateLifeInsurance;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.WindUpGroups;
import com.jagsits.financial.corporate.tax.WindUpPaidOut;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.AsStood;
import com.jagsits.financial.estate.SharesAtDeathCalculator.AtDeath;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.Map;
import lombok.RequiredArgsConstructor;

/**
 * One run's holdings' values immediately before the deaths (s. 70(5)(a)): each one's part of the route-free wind-up of
 * the corporations as they stood then, each policy at its value then, the carry-backs cut to what the losses leave.
 */
@RequiredArgsConstructor
final class ValueAtDeath {

    private final RunContext context;
    private final PayoutParts parts;
    private final Year windUpYear;
    private final CorporateTaxCalculator corporateTaxCalculator;

    /**
     * The holding's fair market value immediately before the death (s. 70(5)(a)): its part of the route-free
     * wind-up of the corporations as they stood then (the deceased's atDeaths entry, else atDeath, else the
     * request's) paying the parents' holders the
     * most (a convention, docs/model/shares-at-death.md), each policy at its value then (policiesBefore).
     */
    Money valueAtDeath(Holding holding) {
        var groups = context.asking()
                .valueGroups
                .computeIfAbsent(
                        holding.getHolderId(),
                        deceased -> context.asking()
                                .valueGroupsAsStood
                                .computeIfAbsent(asStood(deceased), this::valueGroups));
        var whole = groups.windUp(holding.getCorporationId());
        context.asking().tables = context.asking().tables.plus(groups.tables());
        return parts.part(whole, holding).fundsDistributed();
    }

    /**
     * The value immediately before the death of the deceased's shares of a holding passing to the spouse or a spouse
     * trust: where the route-free wind-up of the corporations as they stood shares its payout by class, what it
     * distributes the deceased's shares of the holding's class (s. 84(2)); else the holding's part of the payout, as
     * {@link #valueAtDeath}.
     */
    Money classValueAtDeath(Holding holding) {
        var shareClass = holding.findShareClassId();
        if (shareClass.isEmpty()) {
            return valueAtDeath(holding);
        }
        var groups = context.asking()
                .valueGroups
                .computeIfAbsent(
                        holding.getHolderId(),
                        deceased -> context.asking()
                                .valueGroupsAsStood
                                .computeIfAbsent(asStood(deceased), this::valueGroups));
        var whole = groups.windUp(holding.getCorporationId());
        context.asking().tables = context.asking().tables.plus(groups.tables());
        if (whole.shareClasses().isEmpty()) {
            return parts.part(whole, holding).fundsDistributed();
        }
        String deceased = holding.getHolderId().value();
        return whole.shareClasses().stream()
                .filter(k -> k.id().equals(shareClass.get()))
                .flatMap(k -> k.shareholders().stream())
                .filter(h -> h.holderId().value().equals(deceased))
                .map(WindUpPaidOut.ShareClass.Holder::fundsDistributed)
                .collect(Money.summing());
    }

    /** The corporations as they stood immediately before the deceased's death, each policy at its value then. */
    private AsStood asStood(PersonId deceased) {
        var at = context.request().atDeathOf(deceased);
        return AsStood.builder()
                .corporations(at
                        .map(AtDeath::getCorporations)
                        .orElse(context.request().getCorporations())
                        .stream()
                        .map(c -> policiesBefore(c, deceased))
                        .toList())
                .outsideAssociates(at.map(AtDeath::getOutsideAssociates)
                        .orElse(context.request().getOutsideAssociates()))
                .precedingYears(at.map(AtDeath::getPrecedingYears)
                        .orElse(context.request().getPrecedingYears()))
                .windUpYear(at.map(AtDeath::getWindUpYear).orElse(windUpYear))
                .build();
    }

    private WindUpGroups valueGroups(AsStood stood) {
        var years = new LinkedHashMap<CorporationId, CorporateTaxYear>();
        stood.corporations().forEach(c -> years.put(c.getId(), c));
        var asStood = context.request().toBuilder()
                .corporations(List.copyOf(years.values()))
                .outsideAssociates(stood.outsideAssociates())
                .build();
        var preceding = stood.precedingYears();
        Year year = stood.windUpYear();
        var associated = DefaultSharesAtDeathCalculator.outsideAssociates(asStood);
        return new WindUpGroups(
                corporateTaxCalculator,
                year,
                context.request().getLawChanges(),
                List.copyOf(years.keySet()),
                id -> getRequired(years, id),
                () -> preceding,
                group -> claimsWithinTheLosses(associated.apply(group), year, preceding),
                Map.of(),
                true);
    }

    /**
     * The value's group with each year's carry-back claims cut to what its own losses leave (s. 111(1)(a), (b):
     * "such portion as the corporation claims" of the loss): the claims are the wind-up year's, kept on the year as
     * it stood immediately before the death, whose loss can be less (a policy's gain on its distribution, s.
     * 148(7)(a), is its income), so they're cut to what it leaves rather than refused (the shares-at-death design's
     * F25, in the history). Leaf corporations are worked without the preceding years (lossesAlone: payout and
     * dividend elections left out so no refund-driven election is refused, and no loss reads them). When a parent
     * with subsidiaries carries back, each parent is cut in topological order with the preceding years and its
     * subsidiaries' settled payouts and dividend splits ({@link CorporateTaxCalculator#tried}), since a
     * subsidiary's refund or dividend split can shrink the parent's s. 112(3) share loss and Schedule 4 losses.
     */
    List<CorporateTaxYear> claimsWithinTheLosses(
            List<CorporateTaxYear> group, Year year, List<CorporateTaxRequest> preceding) {
        if (preceding.isEmpty()) {
            return group;
        }
        boolean anyLeafCarriedBack = false;
        boolean anyParentCarriedBack = false;
        for (var c : group) {
            if (!c.getClaims().getCarryBack().hasPositive()) {
                continue;
            }
            if (c.getWindUp().getSubsidiaries().isEmpty()) {
                anyLeafCarriedBack = true;
            } else {
                anyParentCarriedBack = true;
            }
        }
        if (!anyLeafCarriedBack && !anyParentCarriedBack) {
            return group;
        }
        var cut = new ArrayList<>(group);
        if (anyLeafCarriedBack) {
            var granted = corporateTaxCalculator
                    .calculate(CorporateTaxRequest.builder()
                            .year(year)
                            .corporations(
                                    cut.stream().map(ValueAtDeath::lossesAlone).toList())
                            .lawChanges(context.request().getLawChanges())
                            .build())
                    .corporations();
            for (int i = 0; i < cut.size(); i++) {
                var c = cut.get(i);
                if (c.getWindUp().getSubsidiaries().isEmpty()
                        && c.getClaims().getCarryBack().hasPositive()) {
                    cut.set(i, withCutCarryBack(c, granted));
                }
            }
        }
        if (!anyParentCarriedBack) {
            return cut;
        }
        var groupIds = cut.stream().map(CorporateTaxYear::getId).collect(toSet());
        for (int i = 0; i < cut.size(); i++) {
            var c = cut.get(i);
            if (c.getWindUp().getSubsidiaries().isEmpty()
                    || !c.getClaims().getCarryBack().hasPositive()) {
                continue;
            }
            int current = i;
            var trialCorps = new ArrayList<CorporateTaxYear>(cut.size());
            for (int j = 0; j < cut.size(); j++) {
                var m = withoutFundsDistributed(cut.get(j));
                if (j >= current) {
                    m = m.withClaims(m.getClaims().withCarryBack(CarryBack.ZERO));
                }
                trialCorps.add(m);
            }
            var granted = corporateTaxCalculator
                    .tried(
                            CorporateTaxRequest.builder()
                                    .year(year)
                                    .corporations(trialCorps)
                                    .precedingYears(preceding)
                                    .lawChanges(context.request().getLawChanges())
                                    .build(),
                            groupIds)
                    .corporations();
            cut.set(i, withCutCarryBack(c, granted));
        }
        return cut;
    }

    private static CorporateTaxYear withCutCarryBack(CorporateTaxYear c, Map<CorporationId, CorporateTax> granted) {
        return c.withClaims(c.getClaims()
                .withCarryBack(getRequired(granted, c.getId())
                        .carryBackWithinTheLosses(c.getClaims().getCarryBack())));
    }

    private static CorporateTaxYear withoutFundsDistributed(CorporateTaxYear year) {
        return year.findWindUp()
                .map(windUp -> year.withWindUp(windUp.withFundsDistributed(null)))
                .orElse(year);
    }

    /**
     * {@code year} with its wind-up's payout and dividend elections left out (s. 84(2)'s funds distributed, s. 83(2)
     * on T2054 line 100, s. 184(3), s. 89(14)): the call that grants the claims works without the preceding years,
     * so without the refund their claims bring, and a payout or an election made on that refund could be refused
     * there; the calculator works out the payout and chooses the elections on that call, and its losses read
     * neither.
     */
    private static CorporateTaxYear lossesAlone(CorporateTaxYear year) {
        return year.findWindUp()
                .map(windUp -> year.withWindUp(windUp.withFundsDistributed(null)
                        .withCapitalDividendElected(null)
                        .withSeparateDividend(null)
                        .withEligibleDividendDesignated(null)))
                .orElse(year);
    }

    /**
     * The corporation's year with its policies as they stood immediately before {@code deceased}'s death (s.
     * 70(5.3)): the proceeds received on that death, or on one not before it, not yet received, their Schedule 89
     * row (the policy's lifeInsuranceId) out of its year and the proceeds out of its cash, the policy in force in
     * their place; each policy in force at its cash surrender value where s. 70(5.3) reaches it (on the deceased,
     * or another individual not at arm's length with them), else at its fair market value, property of the wind-up
     * of its own (its cash surrender value and adjusted cost basis then), which corporate tax disposes of
     * (PoliciesOnTheWindingUp: at that basis to a parent under s. 88(1) in kind, s. 88(1)(a)(iii); surrendered for its
     * cash surrender value winding up into a parent otherwise; distributed at its value to holders, s. 84(2); the
     * excess of its cash surrender value over the basis the disposer's income, s. 148(1)); one paid out on an
     * earlier death is its proceeds, already in its cash. Proceeds left out leave out the wind-up's own capital
     * dividend election too.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "70(5.3)", name = "Fair market value")
    CorporateTaxYear policiesBefore(CorporateTaxYear given, PersonId deceased) {
        // The year's own policies are those still in force at the estate's wind-up, its figures then: the value
        // takes the policies as they stood immediately before the death, the request's lifeInsurancePolicies[].
        var year = given.findWindUp()
                .filter(w -> !w.getLifeInsurancePolicies().isEmpty())
                .map(w -> given.withWindUp(w.withLifeInsurancePolicies(List.of())))
                .orElse(given);
        Money proceeds = Money.ZERO;
        var receipts = new HashSet<PolicyId>();
        Money openingCredit = Money.ZERO;
        Money policies = Money.ZERO;
        var inForce = new ArrayList<WindUpYear.LifeInsurancePolicy>();
        for (var policy : context.request().getLifeInsurancePolicies()) {
            if (!policy.getCorporationId().equals(year.getId())) {
                continue;
            }
            var inTheYear = policy.findLifeInsuranceId().flatMap(id -> receiptIn(given, id));
            var receipt = inTheYear.or(() -> context.request().receipt(policy, deceased));
            Money received = receipt.map(CorporateLifeInsurance::getProceeds).orElse(Money.ZERO);
            boolean onTheDeceased = policy.getInsuredId().equals(deceased);
            if (context.request().broughtByTheDeathOf(policy, deceased)) {
                proceeds = proceeds.plus(received);
                if (inTheYear.isPresent()) {
                    inTheYear.flatMap(CorporateLifeInsurance::findId).ifPresent(receipts::add);
                } else if (receipt.isPresent()) {
                    openingCredit = openingCredit.plus(
                            received.minus(receipt.get().getAdjustedCostBasis()).atLeastZero());
                }
            } else if (received.isPositive()) {
                continue;
            }
            Money cashSurrenderValue = policy.cashSurrenderValueAt(deceased);
            Money value = onTheDeceased || policy.getNotAtArmsLengthWith().contains(deceased)
                    ? cashSurrenderValue
                    : policy.fairMarketValueAt(deceased).orElse(cashSurrenderValue);
            policies = policies.plus(value);
            inForce.add(WindUpYear.LifeInsurancePolicy.builder()
                    .cashSurrenderValue(cashSurrenderValue)
                    .adjustedCostBasis(policy.adjustedCostBasisAt(deceased)
                            .orElseThrow(() -> new IllegalStateException(
                                    "A policy in force without its adjusted cost basis: PoliciesAtDeath refuses it")))
                    .fairMarketValue(value.equals(cashSurrenderValue) ? null : value)
                    .build());
        }
        if (receipts.isEmpty() && !proceeds.isPositive() && inForce.isEmpty()) {
            return year;
        }
        // The proceeds come out of its cash with the policies in their place (the shares-at-death design's F23's
        // convention, in the history), then the policies are property of their own, which its wind-up disposes of
        // (corporate tax's PoliciesOnTheWindingUp: at their adjusted cost basis distributed to a parent under s.
        // 88(1)).
        var netted = withoutProceeds(year.getWindUp(), proceeds, policies);
        var windUp = netted.withCash(netted.getCash().minus(policies)).withLifeInsurancePolicies(inForce);
        // An s. 83(2) election made on the wind-up with the proceeds isn't one made without them: the value's
        // wind-up takes corporate tax's own (a convention, docs/model/shares-at-death.md).
        if (!receipts.isEmpty() || proceeds.isPositive()) {
            windUp = windUp.withCapitalDividendElected(null);
        }
        LocalDate death = context.deathOf(deceased).orElseThrow();
        return withoutReceipts(year, receipts, death, openingCredit).withWindUp(windUp);
    }

    /**
     * The wind-up's property without the {@code proceeds} not yet received immediately before the death, the
     * {@code policies} in force in their place in its cash. Where the cash can't hold them, the rest comes out of
     * its investments, as bought with them in the year at their cost (the year's investments at cost, up to their
     * cost base), then the year's other investments pro rata by value, their cost base with them (a convention,
     * docs/model/shares-at-death.md: the plan projects the proceeds invested before the year end, though the death
     * is its last day). What its investments can't hold either it spent after them or owed before them: its cash
     * below nil, the corporation owing more than it held immediately before the death (s. 70(5)(a) values it as it
     * stood).
     */
    private static WindUpYear withoutProceeds(WindUpYear windUp, Money proceeds, Money policies) {
        Money cash = windUp.getCash().minus(proceeds).plus(policies);
        if (!cash.isNegative()) {
            return windUp.withCash(cash);
        }
        Money rest = cash.negate();
        Money value = windUp.getInvestments();
        Money costBase = windUp.getInvestmentsCostBase();
        Money atCost = rest.min(costBase).min(value).atLeastZero();
        value = value.minus(atCost);
        costBase = costBase.minus(atCost);
        Money others = rest.minus(atCost).min(value);
        if (others.isPositive()) {
            var figures = new LinkedHashMap<Boolean, WorkingMoney>();
            figures.put(true, others.toWorking());
            figures.put(false, value.minus(others).toWorking());
            var out = costBase.sharedAmongByFigures(figures);
            costBase = costBase.minus(getRequired(out, true));
            value = value.minus(others);
        }
        Money owing = rest.minus(atCost).minus(others.atLeastZero());
        return windUp.withCash(owing.negate()).withInvestments(value).withInvestmentsCostBase(costBase);
    }

    /** The Schedule 89 row of {@code year} naming the policy {@code id}. */
    private static Optional<CorporateLifeInsurance> receiptIn(CorporateTaxYear year, PolicyId id) {
        return year.getLifeInsurance().stream()
                .filter(row -> row.findId().filter(id::equals).isPresent())
                .findFirst();
    }

    /**
     * {@code year} without the proceeds not yet received immediately before the death: the capital dividend
     * account then without their credit (s. 89(1) "capital dividend account" (d), the proceeds' total over the
     * policies' adjusted cost bases), the account immediately before the death being the opening and the year's
     * events before it. Their Schedule 89 rows in the year ({@code receipts}) come out of it; a credit the year opens
     * with ({@code openingCredit}, received in its year of the death before it, which a wind-up on the next year's
     * first day opens with) is taken out on the death's day by a row with no proceeds and the credit as its basis (a
     * negative row, the receipt reversed, is no year's a request can give).
     */
    private static CorporateTaxYear withoutReceipts(
            CorporateTaxYear year, Set<PolicyId> receipts, LocalDate death, Money openingCredit) {
        var rows = new ArrayList<CorporateLifeInsurance>();
        year.getLifeInsurance().stream()
                .filter(row -> row.findId().filter(receipts::contains).isEmpty())
                .forEach(rows::add);
        if (openingCredit.isPositive()) {
            rows.add(CorporateLifeInsurance.builder()
                    .date(death)
                    .proceeds(Money.ZERO)
                    .adjustedCostBasis(openingCredit)
                    .build());
        }
        return rows.size() == year.getLifeInsurance().size() && receipts.isEmpty() && !openingCredit.isPositive()
                ? year
                : year.withLifeInsurance(rows);
    }

    /**
     * The holding's value: its sharesFairMarketValue given, else its value immediately before the death where the
     * request works it, else its part of its corporation's wind-up {@code wound}.
     */
    Money holdingValue(Holding holding, Map<CorporationId, CorporateTax> wound) {
        return holding.findSharesFairMarketValue()
                .orElseGet(() -> context.request().valueAtDeathWorked()
                        ? valueAtDeath(holding)
                        : holding.isRedeemed()
                                ? onTheRedemptionDay(holding).fundsDistributed()
                                : parts.part(
                                                getRequired(wound, holding.getCorporationId())
                                                        .getWindUp(),
                                                holding)
                                        .fundsDistributed());
    }

    /**
     * The holding's part of the route-free wind-up of the corporations as the request gives them, its corporation's
     * year closed: what its shares are worth on the day after, the redemption's price (the value at death's convention
     * on the corporation's state then, its policies on the deceased at what they paid; docs/model/shares-at-death.md).
     */
    WindUpPaidOut onTheRedemptionDay(Holding holding) {
        var request = context.request();
        var stood = AsStood.builder()
                .corporations(request.getCorporations())
                .outsideAssociates(request.getOutsideAssociates())
                .precedingYears(request.getPrecedingYears())
                .windUpYear(windUpYear)
                .build();
        var groups = context.asking().valueGroupsAsStood.computeIfAbsent(stood, this::valueGroups);
        context.asking().tables = context.asking().tables.plus(groups.tables());
        return parts.part(groups.windUp(holding.getCorporationId()), holding);
    }
}
