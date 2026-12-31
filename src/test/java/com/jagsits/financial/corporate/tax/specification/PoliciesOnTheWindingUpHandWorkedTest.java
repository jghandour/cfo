package com.jagsits.financial.corporate.tax.specification;

import static com.jagsits.financial.corporate.tax.specification.SpineHandWorkedTest.dollars;

import com.jagsits.financial.common.specification.corporate.CorporateTaxCase;
import com.jagsits.financial.common.specification.corporate.Schedule1;
import com.jagsits.financial.common.specification.corporate.SubsidiaryWindUp;
import com.jagsits.financial.common.specification.corporate.WindUpModel;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A winding-up corporation's life insurance policies, worked by hand from ITA s. 88(1), 148(1), (7), (9), 248(1) "cost
 * amount" (f) and 84(2) before the model ran: a policy of $100,000 cash surrender value, a $60,000 adjusted cost basis
 * and a $120,000 fair market value, on each route.
 */
class PoliciesOnTheWindingUpHandWorkedTest implements WithAssertions {

    private static final WindUpModel.Policy POLICY = WindUpModel.Policy.builder()
            .cashSurrenderValue(dollars(100_000))
            .adjustedCostBasis(dollars(60_000))
            .fairMarketValue(dollars(120_000))
            .build();

    /**
     * No parent: distributed to its holders in kind on the winding-up, "by distribution from a corporation" (s.
     * 148(7)): proceeds the greatest of its value ($100,000, its cash surrender value, s. 148(9) "value" (a)), the
     * consideration (none) and its basis ($60,000), so $100,000; s. 148(1) income $40,000. It counts at its fair market
     * value, $120,000, among the property distributed (s. 84(2)(a)): what it has is $10,000 + $120,000 = $130,000. Its
     * income a property source of its own: Schedule 1's net income $40,000.
     */
    @Test
    void distributedInKindWithNoParent() {
        var c = case_(facts(List.of()));

        var disposed = WindUpModel.disposed(c);

        assertThat(disposed.statements().policyIncomes()).containsExactly(dollars(40_000));
        assertThat(disposed.windUp().cash()).isEqualByComparingTo("130000");
        assertThat(disposed.windUp().policies()).isEmpty();
        assertThat(Schedule1.of(disposed).netIncome()).isEqualByComparingTo("40000");
    }

    /**
     * With a parent holding every share and paying out before the winding-up, or selling its property and paying the
     * money out on it, it surrenders the policy: proceeds its cash surrender value, $100,000 ("proceeds of the
     * disposition" (a), no policy loan), in its money, not its $120,000 value; income $40,000 all the same.
     */
    @Test
    void surrenderedWithAParent() {
        var c = case_(facts(List.of(WindUpModel.Holder.builder()
                .id("parent")
                .holdings(List.of(WindUpModel.Holding.builder()
                        .shareClass("common")
                        .shares(BigDecimal.valueOf(100))
                        .adjustedCostBase(dollars(1))
                        .build()))
                .notAtArmsLength(Set.of())
                .build())));

        var disposed = WindUpModel.disposed(c);

        assertThat(disposed.statements().policyIncomes()).containsExactly(dollars(40_000));
        assertThat(disposed.windUp().cash()).isEqualByComparingTo("110000");
    }

    /**
     * A basis past the cash surrender value: proceeds the basis on a distribution (s. 148(7)(a)(iii)), the cash value
     * on a surrender; either way no income, and s. 148(1) gives no loss.
     */
    @Test
    void noIncomeAndNoLossBelowItsBasis() {
        var under = POLICY.toBuilder().adjustedCostBasis(dollars(130_000)).build();

        assertThat(under.income()).isZero();
        assertThat(under.toBuilder().adjustedCostBasis(dollars(100_000)).build().income())
                .isZero();
        assertThat(under.toBuilder()
                        .adjustedCostBasis(new BigDecimal("99999.99"))
                        .build()
                        .income())
                .isEqualByComparingTo("0.01");
    }

    /**
     * A fair market value left out: the cash surrender value its value among the property distributed.
     */
    @Test
    void valueLeftOutIsTheCashValue() {
        assertThat(POLICY.toBuilder().fairMarketValue(null).build().value()).isEqualByComparingTo("100000");
    }

    /**
     * A subsidiary distributing its property to the parent holding every share (s. 88(1)): the policy deemed disposed
     * of for its cost amount ((a)(iii)), its adjusted cost basis (not capital property, s. 39(1)(a)(iii); s. 248(1)
     * "cost amount" (f)), $60,000: no s. 148(1) income, s. 88(1) applying "notwithstanding any other provision", s.
     * 148(7) among them. The parent's cost the same ((c)(ii), no bump: not capital property); it holds the policy for
     * its own wind-up, its basis $60,000, its cash value and value unchanged; (d)(i)'s net cost amount counts $60,000.
     * Its property distributed counts it at its value, $120,000 (s. 84(2)(a)'s "funds or property distributed").
     */
    @Test
    void distributedToItsParentAtItsCostAmount() {
        var sub = facts(List.of());
        assertThat(SubsidiaryWindUp.policiesValue(sub)).isEqualByComparingTo("120000");
        var holding = SubsidiaryWindUp.Holding.builder()
                .share(BigDecimal.ONE)
                .parent(true)
                .propertyDistributed(true)
                .build();
        var parent = case_(WindUpModel.Facts.builder().build());

        var with = SubsidiaryWindUp.with(parent, case_(sub), holding, null);

        assertThat(with.windUp().policies()).containsExactly(POLICY);
        assertThat(with.statements().policyIncomes()).isEmpty();
    }

    private static WindUpModel.Facts facts(List<WindUpModel.Holder> holders) {
        return WindUpModel.Facts.builder()
                .cash(dollars(10_000))
                .shareClasses(List.of(
                        new WindUpModel.ShareClass("common", BigDecimal.ZERO, null, BigDecimal.valueOf(100), null)))
                .shareholders(holders)
                .policies(List.of(POLICY))
                .build();
    }

    private static CorporateTaxCase case_(WindUpModel.Facts facts) {
        return CorporateTaxCase.builder().windUp(facts).build();
    }
}
