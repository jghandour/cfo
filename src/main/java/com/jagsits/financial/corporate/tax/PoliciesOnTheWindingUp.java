package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Money;
import java.util.ArrayList;
import java.util.List;

/**
 * The wind-ups' interests in life insurance policies (WindUpYear.lifeInsurancePolicies), each disposed of
 * once, by the first corporation up the chain that doesn't distribute its property to its parent under s. 88(1):
 *
 * <ul>
 *   <li>A subsidiary distributing its property to its parent (the parent's {@code propertyDistributed}) disposes of the
 *       policy for its cost amount immediately before the winding-up (s. 88(1)(a)(iii), "notwithstanding any other
 *       provision of this Act", so s. 148(7)'s proceeds give way), its adjusted cost basis (s. 248(1) "cost amount" (f):
 *       an interest in a life insurance policy isn't capital property, s. 39(1)(a)(iii), and its cost for computing
 *       income is the basis s. 148(1) takes off), with no income. It distributes the policy at its value, among what it
 *       distributes, counted at that basis in its net cost amount ((d)(i): {@link #excessHeld}); the parent's cost is the
 *       basis ((c)), which no bump reaches (not capital property).
 *   <li>A subsidiary winding up into its parent otherwise (paying out before the winding-up, or selling what it has and
 *       distributing on it, {@code distributedOnWindingUp}) turns its property into money, so it surrenders the policy:
 *       its proceeds are its cash surrender value (s. 148(9) "proceeds of the disposition" (a)), in its cash; s. 88(1)(a)
 *       reaches only property distributed, here the money.
 *   <li>A corporation winding up to its holders under s. 84(2) distributes the policy to them in kind, among the funds
 *       or property distributed at its fair market value (s. 84(2)(a)); s. 148(7) deems its proceeds the greatest of its
 *       value (s. 148(9) "value": its cash surrender value), the consideration (none) and its basis.
 * </ul>
 *
 * Either way the disposer's income is the excess of the proceeds over the basis (s. 148(1)), the excess of the cash
 * surrender value over the basis, if any: Subdivision d other income (s. 56(1)(j)), excluded from s. 129(4) aggregate
 * investment income, included in s. 125(7)(c)(ii) adjusted aggregate investment income (Schedule 7 line 715) and
 * Schedule 7 Part 6 line 520 (its year's lifeInsurancePolicyIncome).
 */
final class PoliciesOnTheWindingUp {

    private PoliciesOnTheWindingUp() {}

    /** {@code request} with each policy's income in the year of the corporation disposing of it (s. 148(1)). */
    static CorporateTaxRequest withIncome(CorporateTaxRequest request) {
        var all = request.getCorporations();
        if (none(all)) {
            return request;
        }
        return request.withCorporations(all.stream()
                .map(c -> {
                    Money income = income(c, all);
                    var investmentIncome = c.getInvestmentIncome();
                    return income.isZero()
                            ? c
                            : c.withInvestmentIncome(investmentIncome.withLifeInsurancePolicyIncome(investmentIncome
                                    .getLifeInsurancePolicyIncome()
                                    .plus(income)));
                })
                .toList());
    }

    /**
     * What the policies add to all {@code c} has to distribute after its tax: its own at their value where it passes them
     * to its parent in kind; disposed of by it, what it gets for each (its cash surrender value surrendered, its fair
     * market value distributed in kind), less the value of those it received from its subsidiaries in kind (already in
     * what they paid it).
     */
    static Money distributed(CorporateTaxYear c, List<CorporateTaxYear> all) {
        if (c.findWindUp().isEmpty() || none(all) || passesToContinuingParent(c, all)) {
            return Money.ZERO;
        }
        boolean passes = passesToItsParent(c, all);
        Money total = Money.ZERO;
        for (var policy : c.getWindUp().getLifeInsurancePolicies()) {
            total = total.plus(passes ? policy.value() : disposedFor(c, policy));
        }
        if (!passes) {
            for (var policy : received(c, all)) {
                total = total.plus(disposedFor(c, policy).minus(policy.value()));
            }
        }
        return total;
    }

    /**
     * Of what {@code c} distributes to its parent in kind, the policies' value over their cost amount, their basis
     * (those it holds and those its subsidiaries passed it): what its net cost amount ((d)(i)) leaves out.
     */
    static Money excessHeld(CorporateTaxYear c, List<CorporateTaxYear> all) {
        if (c.findWindUp().isEmpty() || none(all)) {
            return Money.ZERO;
        }
        Money excess = Money.ZERO;
        for (var policy : held(c, all)) {
            excess = excess.plus(policy.value().minus(policy.getAdjustedCostBasis()));
        }
        return excess;
    }

    /** The income of {@code c} disposing of the policies it holds and receives (s. 148(1)); passing them on, none. */
    private static Money income(CorporateTaxYear c, List<CorporateTaxYear> all) {
        if (c.findWindUp().isEmpty() || passesToParent(c, all)) {
            return Money.ZERO;
        }
        Money income = Money.ZERO;
        for (var policy : held(c, all)) {
            income = income.plus(policy.incomeOnDisposition());
        }
        return income;
    }

    /** Whether {@code c} distributes its policies to its parent in kind (s. 88(1)(a)(iii)). */
    static boolean passesToParent(CorporateTaxYear c, List<CorporateTaxYear> all) {
        return passesToItsParent(c, all) || passesToContinuingParent(c, all);
    }

    /** Whether {@code c} holds any life insurance policies of its own or received from its subsidiaries. */
    static boolean holdsAny(CorporateTaxYear c, List<CorporateTaxYear> all) {
        return c.findWindUp().isPresent() && !none(all) && !held(c, all).isEmpty();
    }

    /** Adjusted cost basis of all life insurance policies {@code c} holds and receives (ITA s. 88(1)(d)(i)). */
    static Money costAmountHeld(CorporateTaxYear c, List<CorporateTaxYear> all) {
        if (c.findWindUp().isEmpty() || none(all)) {
            return Money.ZERO;
        }
        Money total = Money.ZERO;
        for (var policy : held(c, all)) {
            total = total.plus(policy.getAdjustedCostBasis());
        }
        return total;
    }

    /**
     * What {@code c} gets for the policy disposing of it: winding up into a parent (not in kind), it surrenders it, its
     * cash surrender value; to its holders under s. 84(2), its fair market value distributed.
     */
    private static Money disposedFor(CorporateTaxYear c, WindUpYear.LifeInsurancePolicy policy) {
        return c.getWindUp().findParent().isPresent() ? policy.getCashSurrenderValue() : policy.value();
    }

    /** Its own policies and those its subsidiaries distributing their property to it pass it. */
    private static List<WindUpYear.LifeInsurancePolicy> held(CorporateTaxYear c, List<CorporateTaxYear> all) {
        var held = new ArrayList<>(c.getWindUp().getLifeInsurancePolicies());
        held.addAll(received(c, all));
        return held;
    }

    private static List<WindUpYear.LifeInsurancePolicy> received(CorporateTaxYear c, List<CorporateTaxYear> all) {
        var received = new ArrayList<WindUpYear.LifeInsurancePolicy>();
        for (var subsidiary : c.getWindUp().getSubsidiaries()) {
            if (subsidiary.isPropertyDistributed()) {
                all.stream()
                        .filter(s -> s.getId().equals(subsidiary.getCorporationId())
                                && s.findWindUp().isPresent())
                        .findFirst()
                        .ifPresent(s -> received.addAll(held(s, all)));
            }
        }
        return received;
    }

    /** Whether {@code c} distributes its property to its parent under s. 88(1). */
    private static boolean passesToItsParent(CorporateTaxYear c, List<CorporateTaxYear> all) {
        var id = c.getId();
        for (var p : all) {
            var windUp = p.findWindUp().orElse(null);
            if (windUp == null) {
                continue;
            }
            for (var s : windUp.getSubsidiaries()) {
                if (s.isPropertyDistributed() && s.getCorporationId().equals(id)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Whether {@code c} distributes its property in kind to a parent that stays open (not winding up in this year,
     * receiving {@code c}'s distribution via {@code subsidiaryDistributions}, s. 88(1)(a)(iii), (d.1)).
     */
    private static boolean passesToContinuingParent(CorporateTaxYear c, List<CorporateTaxYear> all) {
        if (c.findWindUp().isEmpty() || c.getWindUp().isDistributedOnWindingUp()) {
            return false;
        }
        return all.stream()
                .filter(p -> p.findWindUp().isEmpty() && ParentsOfTheWindUps.windsUpInto(c, p.getId()))
                .flatMap(p -> p.getSubsidiaryDistributions().stream())
                .anyMatch(d -> d.getCorporationId().equals(c.getId()));
    }

    private static boolean none(List<CorporateTaxYear> all) {
        for (var c : all) {
            var windUp = c.findWindUp().orElse(null);
            if (windUp != null && !windUp.getLifeInsurancePolicies().isEmpty()) {
                return false;
            }
        }
        return true;
    }
}
