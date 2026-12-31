package com.jagsits.financial.planning.household.drawdown;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.registered.WithholdingSchedule;
import com.jagsits.financial.planning.funding.FundingContext;
import com.jagsits.financial.planning.funding.Offer;
import com.jagsits.financial.planning.funding.Withholding;
import com.jagsits.financial.planning.household.funding.ScheduledWithholding;
import java.math.BigDecimal;
import java.util.*;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * The ORDER rule's funding: accounts in order, and a couple's RRSPs shared by equal incomes or by balances. A unit test
 * because its cases are the split's own arithmetic on offers it's handed (a level reached to the cent, one owner at
 * their cap, a withdrawal grossed up just past a withholding tier), which a plan reaches only through its taxes and
 * withholding; drawdown-order, drawdown-equalize and drawdown-proportional cover the splits in a plan.
 */
@NullMarked
class OrderedFundingTest implements WithAssertions {

    private static final AccountId CASH = AccountId.of("cash");
    private static final AccountId RRSP_A = AccountId.of("rrsp-alex");
    private static final AccountId RRSP_A2 = AccountId.of("rrsp-alex-2");
    private static final AccountId RRSP_S = AccountId.of("rrsp-sam");
    private static final AccountId TFSA = AccountId.of("tfsa");
    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final List<FundingSourceId> ORDER = List.of(CASH, RRSP_A, RRSP_A2, RRSP_S, TFSA);

    /** Withholding (on accounts listed in `withheld`): 10% to $5,000, 20% to $15,000, 30% over. */
    private static final Withholding TIERS = ScheduledWithholding.builder()
            .schedule(WithholdingSchedule.builder()
                    .exempt(Money.ZERO)
                    .limits(List.of(Money.of(5_000), Money.of(15_000)))
                    .rates(List.of(Rate.of("0.10"), Rate.of("0.20"), Rate.of("0.30")))
                    .build())
            .build();

    private final Map<FundingSourceId, Money> available = new LinkedHashMap<>();
    private final Set<FundingSourceId> withheld = new HashSet<>();
    private final Context context = new Context();

    @Test
    void inOrderTakesOneAccountAfterAnother() {
        available.put(CASH, Money.of(1_000));
        available.put(RRSP_A, Money.of(5_000));
        available.put(RRSP_S, Money.of(5_000));

        var taken = allocate(Drawdown.Split.IN_ORDER, 8_000);

        assertThat(taken)
                .containsExactly(
                        entry(CASH, Money.of(1_000)), entry(RRSP_A, Money.of(5_000)), entry(RRSP_S, Money.of(2_000)));
    }

    @Test
    void equalizeBringsTheLowerIncomeUpThenSharesEvenly() {
        context.income.put(ALEX, Money.of(10_000));
        context.income.put(SAM, Money.of(30_000));
        available.put(RRSP_A, Money.of(50_000));
        available.put(RRSP_S, Money.of(50_000));

        var taken = allocate(Drawdown.Split.EQUALIZE, 30_000);
        assertCents(taken.get(RRSP_A), 25_000);
        assertCents(taken.get(RRSP_S), 5_000);

        taken = allocate(Drawdown.Split.EQUALIZE, 10_000);
        assertCents(taken.get(RRSP_A), 10_000);
        assertThat(taken.getOrDefault(RRSP_S, Money.ZERO).isZero()).isTrue();
    }

    @Test
    void equalizeGivesTheRestToTheOtherWhenOneIsAtTheirCap() {
        context.income.put(ALEX, Money.of(10_000));
        context.income.put(SAM, Money.of(30_000));
        available.put(RRSP_A, Money.of(50_000));
        // Sam's draw is limited to the room under an INCOME_CAP.
        available.put(RRSP_S, Money.of(2_000));

        var taken = allocate(Drawdown.Split.EQUALIZE, 30_000);

        assertCents(taken.get(RRSP_A), 28_000);
        assertCents(taken.get(RRSP_S), 2_000);
    }

    @Test
    void anOwnersShareComesFromTheirAccountsInOrder() {
        available.put(RRSP_A, Money.of(3_000));
        available.put(RRSP_A2, Money.of(10_000));
        available.put(RRSP_S, Money.of(10_000));

        var taken = allocate(Drawdown.Split.EQUALIZE, 10_000);

        assertCents(taken.get(RRSP_A), 3_000);
        assertCents(taken.get(RRSP_A2), 2_000);
        assertCents(taken.get(RRSP_S), 5_000);
    }

    @Test
    void proportionalTakesTheSameFractionOfUnevenBalances() {
        available.put(RRSP_A, Money.of(100_000));
        available.put(RRSP_S, Money.of(300_000));

        var taken = allocate(Drawdown.Split.PROPORTIONAL, 40_000);

        assertCents(taken.get(RRSP_A), 10_000);
        assertCents(taken.get(RRSP_S), 30_000);
    }

    @Test
    void theGroupIsDrawnWhereItsFirstAccountIsListed() {
        available.put(CASH, Money.of(1_000));
        available.put(RRSP_A, Money.of(3_000));
        available.put(RRSP_S, Money.of(3_000));
        available.put(TFSA, Money.of(10_000));

        var taken = allocate(Drawdown.Split.EQUALIZE, 8_000);

        assertThat(taken.get(CASH)).isEqualTo(Money.of(1_000));
        assertCents(taken.get(RRSP_A), 3_000);
        assertCents(taken.get(RRSP_S), 3_000);
        assertCents(taken.get(TFSA), 1_000);
    }

    @Test
    void withholdingUpToATierEdgeStaysInTheLowerTier() {
        withheld.addAll(List.of(RRSP_A, RRSP_S));
        available.put(RRSP_A, Money.of(50_000));
        available.put(RRSP_S, Money.of(50_000));

        // 5,000 gross each at 10% nets exactly 4,500.
        var taken = allocate(Drawdown.Split.EQUALIZE, 9_000);

        assertCents(taken.get(RRSP_A), 4_500);
        assertCents(taken.get(RRSP_S), 4_500);
    }

    @Test
    void withholdingPastATierEdgeTakesTheSmallestDrawThatCovers() {
        withheld.addAll(List.of(RRSP_A, RRSP_S));
        available.put(RRSP_A, Money.of(50_000));
        available.put(RRSP_S, Money.of(50_000));

        // A cent more than the 10% tier can deliver: about 5,625 gross each at 20%.
        var taken = allocate(Drawdown.Split.EQUALIZE, "9000.02");

        assertCents(taken.get(RRSP_A), "4500.01");
        assertCents(taken.get(RRSP_S), "4500.01");
        assertThat(taken.get(RRSP_A).plus(taken.get(RRSP_S)).isLessThan(Money.of("9000.02")))
                .isFalse();
    }

    private Map<FundingSourceId, Money> allocate(Drawdown.Split split, long amount) {
        return allocate(split, String.valueOf(amount));
    }

    private Map<FundingSourceId, Money> allocate(Drawdown.Split split, String amount) {
        var offers = new LinkedHashMap<FundingSourceId, Offer>();
        available.forEach((id, fundable) -> offers.put(
                id,
                Offer.builder()
                        .maximum(fundable)
                        .fundable(fundable)
                        .taxableOwner(owner(id))
                        .withholding(withheld.contains(id) ? TIERS : Withholding.NONE)
                        .build()));
        return split.policy(ORDER).allocate(Money.of(amount), offers, context);
    }

    private static @Nullable PersonId owner(FundingSourceId accountId) {
        if (accountId.equals(RRSP_A) || accountId.equals(RRSP_A2)) {
            return ALEX;
        }
        return accountId.equals(RRSP_S) ? SAM : null;
    }

    private void assertCents(Money actual, long expected) {
        assertCents(actual, String.valueOf(expected));
    }

    private void assertCents(Money actual, String expected) {
        assertThat(actual).isNotNull();
        assertThat(actual.amount()).isCloseTo(new BigDecimal(expected), within(new BigDecimal("0.01")));
    }

    private static final class Context implements FundingContext {
        final Map<PersonId, Money> income = new HashMap<>(Map.of(ALEX, Money.ZERO, SAM, Money.ZERO));

        @Override
        public Money committedIncome(PersonId personId) {
            return income.get(personId);
        }
    }
}
