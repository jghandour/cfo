package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.IncomeTargetId;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.household.drawdown.Drawdown;
import com.jagsits.financial.planning.household.drawdown.GisCeiling;
import com.jagsits.financial.planning.household.drawdown.IncomeTarget;
import com.jagsits.financial.planning.optimization.SourceOrder.Group;
import com.jagsits.financial.planning.person.Taxpayer;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;

/**
 * A named strategy: a recipe for the Strategy page's order of sources, how a couple's registered draws are shared and
 * the taxable income targets, made for a plan by the StrategyPlanner (its conversions and corporations' settings left
 * as they are). Targets are in startDate dollars, from the plan's first year's tables.
 */
@RequiredArgsConstructor
public enum Strategy {
    /**
     * Non-registered first, then RRSPs, RRIFs and LIFs, the corporations, and TFSAs last; incomes equalized; no
     * targets.
     */
    BALANCED(Orders.BALANCED),
    /**
     * RRSPs, RRIFs and LIFs first, then as balanced; each person with one has their income topped up from them to the
     * top of the federal first bracket from their retirement until their OAS starts (for life without OAS).
     */
    RRSP_MELTDOWN(Orders.REGISTERED_FIRST) {
        @Override
        Optional<IncomeTarget> target(Taxpayer person, Targets targets) {
            return targets.registeredFloor(person, federalBracketTop(1))
                    .map(t -> t.ends(person.findOas().isPresent() ? targets.oasStart(person) : null)
                            .build());
        }
    },
    /**
     * As balanced, and each person with an RRSP, RRIF or LIF has their income topped up to the top of the federal first
     * bracket from their retirement, for life.
     */
    FILL_THE_BRACKET(Orders.BALANCED) {
        @Override
        Optional<IncomeTarget> target(Taxpayer person, Targets targets) {
            return targets.registeredFloor(person, federalBracketTop(1)).map(IncomeTarget.IncomeTargetBuilder::build);
        }
    },
    /**
     * As balanced, and each person's RRSP and RRIF draws for a shortfall held under the OAS recovery threshold once
     * their OAS starts.
     */
    UNDER_THE_OAS_RECOVERY_THRESHOLD(Orders.BALANCED) {
        @Override
        Optional<IncomeTarget> target(Taxpayer person, Targets targets) {
            return person.findOas()
                    .map(_ -> IncomeTarget.builder()
                            .id(targets.idOf(person))
                            .personId(person.getId())
                            .starts(targets.oasStart(person))
                            .ceiling(PlanAmount.OasRecoveryThreshold.builder().build())
                            .build());
        }
    },
    /**
     * As balanced, with registered accounts after TFSAs, and the household's RRSP and RRIF draws for a shortfall held
     * under the GIS income cut-off once OAS starts.
     */
    UNDER_THE_GIS_THRESHOLD(Orders.REGISTERED_AFTER_TFSA) {
        @Override
        Optional<GisCeiling> gisCeiling(Targets targets) {
            return targets.earliestOasStart()
                    .map(starts -> GisCeiling.builder().starts(starts).build());
        }
    },
    /**
     * The corporations first, then as balanced.
     */
    CORPORATIONS_FIRST(List.of(Group.CORPORATION, Group.NON_REGISTERED, Group.REGISTERED, Group.TAX_FREE)),
    /**
     * As balanced, but the corporations last.
     */
    CORPORATIONS_LAST(List.of(Group.NON_REGISTERED, Group.REGISTERED, Group.TAX_FREE, Group.CORPORATION)),
    /**
     * As balanced, but a couple's registered draws shared by their balances (the split PROPORTIONAL).
     */
    PROPORTIONAL(Orders.BALANCED, Drawdown.Split.PROPORTIONAL),
    /**
     * As RRSP meltdown, but the floor kept until the RRSPs must have become RRIFs: through the year each owner turns 71
     * (reference/registered/rrsp.json).
     */
    RRSP_MELTDOWN_TO_71(Orders.REGISTERED_FIRST) {
        @Override
        Optional<IncomeTarget> target(Taxpayer person, Targets targets) {
            return targets.registeredFloor(person, federalBracketTop(1))
                    .map(t -> t.ends(targets.latestRrifStart(person)).build());
        }
    },
    /**
     * As filling the bracket, the money topped up beyond the year's spending deposited to the owner's TFSA (within its
     * room; the rest to the cash-flow account).
     */
    FILL_THE_BRACKET_INTO_TFSA(Orders.BALANCED) {
        @Override
        Optional<IncomeTarget> target(Taxpayer person, Targets targets) {
            return targets.registeredFloor(person, federalBracketTop(1))
                    .map(t -> t.depositToId(targets.tfsaOf(person).orElse(null)).build());
        }
    },
    /**
     * RRSPs, RRIFs and LIFs first, then as balanced; each owner's income topped up to the top of the federal second
     * bracket from their retirement, for life: what's left at death is taxed at the top rates.
     */
    EMPTY_RRSPS_BEFORE_DEATH(Orders.REGISTERED_FIRST) {
        @Override
        Optional<IncomeTarget> target(Taxpayer person, Targets targets) {
            return targets.registeredFloor(person, federalBracketTop(2)).map(IncomeTarget.IncomeTargetBuilder::build);
        }
    };

    @SuppressWarnings("ImmutableEnumChecker") // always a List.of, unmodifiable
    private final List<Group> order;

    private final Drawdown.Split coupleSplit;

    Strategy(List<Group> order) {
        this(order, Drawdown.Split.EQUALIZE);
    }

    List<Group> order() {
        return order;
    }

    Drawdown.Split coupleSplit() {
        return coupleSplit;
    }

    Optional<IncomeTarget> target(Taxpayer person, Targets targets) {
        return Optional.empty();
    }

    Optional<GisCeiling> gisCeiling(Targets targets) {
        return Optional.empty();
    }

    interface Targets {

        /**
         * A floor from the person's retirement, for life, if they own an RRSP, RRIF or LIF (a top-up's default
         * sources).
         */
        Optional<IncomeTarget.IncomeTargetBuilder> registeredFloor(Taxpayer person, PlanAmount floor);

        PlanDate oasStart(Taxpayer person);

        /** The earliest OAS start among the plan's taxpayers, empty if none has OAS. */
        Optional<PlanDate> earliestOasStart();

        /**
         * When the person's RRSPs must have become RRIFs by: January 1 after the year of the latest conversion
         * (reference/registered/rrsp.json).
         */
        PlanDate latestRrifStart(Taxpayer person);

        Optional<AccountId> tfsaOf(Taxpayer person);

        IncomeTargetId idOf(Taxpayer person);
    }

    private static PlanAmount federalBracketTop(int bracket) {
        return PlanAmount.FederalBracket.builder().bracket(bracket).build();
    }

    private static final class Orders {
        static final List<Group> BALANCED =
                List.of(Group.NON_REGISTERED, Group.REGISTERED, Group.CORPORATION, Group.TAX_FREE);
        static final List<Group> REGISTERED_FIRST =
                List.of(Group.REGISTERED, Group.NON_REGISTERED, Group.CORPORATION, Group.TAX_FREE);
        static final List<Group> REGISTERED_AFTER_TFSA =
                List.of(Group.NON_REGISTERED, Group.CORPORATION, Group.TAX_FREE, Group.REGISTERED);
    }
}
