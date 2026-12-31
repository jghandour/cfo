package com.jagsits.financial.planning.optimization;

import static org.apache.commons.lang3.StringUtils.lowerCase;
import static org.apache.commons.lang3.StringUtils.replaceChars;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.IncomeTargetId;
import com.jagsits.financial.personal.registered.RrspRules;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.ContributionRoom;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.household.drawdown.IncomeTarget;
import com.jagsits.financial.planning.optimization.StrategyChoice.Preset;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.util.Comparator;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultStrategyPlanner implements StrategyPlanner {

    private final RrspRules rrspRules;

    @Override
    public Preset preset(ProjectionRequest plan, Strategy strategy) {
        var targets = new PlanTargets(plan, strategy);
        // Alone, the plan's own split: it shares nothing.
        return Preset.builder()
                .strategy(strategy)
                .sources(plan.getDrawdown()
                        .findSources()
                        .map(s -> SourceOrder.inGroups(s, plan, strategy.order()))
                        .orElse(null))
                .split(plan.getTaxpayers().size() < 2 ? plan.getDrawdown().getSplit() : strategy.coupleSplit())
                .incomeTargets(plan.getTaxpayers().stream()
                        .flatMap(p -> strategy.target(p, targets).stream())
                        .toList())
                .gisCeiling(strategy.gisCeiling(targets).orElse(null))
                .build();
    }

    @RequiredArgsConstructor
    private final class PlanTargets implements Strategy.Targets {
        private final ProjectionRequest plan;
        private final Strategy strategy;

        @Override
        public Optional<IncomeTarget.IncomeTargetBuilder> registeredFloor(Taxpayer person, PlanAmount floor) {
            return ownsRegistered(plan, person)
                    ? Optional.of(IncomeTarget.builder()
                            .id(idOf(person))
                            .personId(person.getId())
                            .starts(PlanDate.Retirement.builder()
                                    .personId(person.getId())
                                    .build())
                            .floor(floor))
                    : Optional.empty();
        }

        @Override
        public PlanDate oasStart(Taxpayer person) {
            return PlanDate.PensionStart.builder()
                    .personId(person.getId())
                    .pension(LifeEvent.Pension.OAS)
                    .build();
        }

        @Override
        public Optional<PlanDate> earliestOasStart() {
            return plan.getTaxpayers().stream()
                    .filter(p -> p.findOas().isPresent())
                    .min(Comparator.comparing(Taxpayer::getBirthDate))
                    .map(this::oasStart);
        }

        @Override
        public PlanDate latestRrifStart(Taxpayer person) {
            return PlanDate.YearAfter.builder()
                    .event(PlanDate.Age.builder()
                            .personId(person.getId())
                            .age(rrspRules.latestConversionAge())
                            .build())
                    .build();
        }

        @Override
        public Optional<AccountId> tfsaOf(Taxpayer person) {
            var room = ContributionRoom.Tfsa.of(person.getId());
            return plan.getAccounts().stream()
                    .filter(a -> a.findRoom().filter(room::equals).isPresent())
                    .map(Account::getId)
                    .findFirst();
        }

        @Override
        public IncomeTargetId idOf(Taxpayer person) {
            return IncomeTargetId.of(replaceChars(lowerCase(strategy.name(), Locale.ROOT), '_', '-') + "-"
                    + person.getId().value());
        }
    }

    private static boolean ownsRegistered(ProjectionRequest plan, Taxpayer person) {
        return plan.getAccounts().stream()
                .anyMatch(a -> a.taxedOnWithdrawal()
                        && a.findOwnerId().filter(person.getId()::equals).isPresent());
    }
}
