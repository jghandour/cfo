package com.jagsits.financial.planning.optimization.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static java.util.Objects.requireNonNull;
import static org.apache.commons.collections4.CollectionUtils.isEqualCollection;

import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.account.RespAccount;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.household.drawdown.FundingEntry;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.optimization.*;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** Each decision names what it changes in the plan; an order of sources or a strategy lists the plan's own sources. */
@Documented
@Constraint(validatedBy = KnownDecisionReferences.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface KnownDecisionReferences {

    String message() default "must name a taxpayer in the plan";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    interface Decided {
        ProjectionRequest getPlan();

        Map<String, List<DecisionVariable>> decisionVariablesByField();
    }

    class Validator implements ConstraintValidator<KnownDecisionReferences, Decided> {

        // Runs before validation: the request's fields can be null.
        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(@Nullable Decided request, ConstraintValidatorContext context) {
            if (request == null || request.getPlan() == null) {
                return true;
            }
            var violations = new Violations(context);
            var plan = request.getPlan();
            for (var entry : request.decisionVariablesByField().entrySet()) {
                var field = entry.getKey();
                var variables = entry.getValue();
                if (variables == null) {
                    continue;
                }
                for (int i = 0; i < variables.size(); i++) {
                    var problem = problem(plan, variables.get(i));
                    if (problem != null) {
                        violations.at(problem.message(), field, i, problem.field());
                    }
                }
            }
            return violations.none();
        }

        @Builder(toBuilder = true)
        private record Problem(String field, String message) {
            private Problem {
                requireNonNull(field);
                requireNonNull(message);
            }
        }

        private static boolean otherSources(List<FundingEntry> order, List<FundingEntry> plan) {
            return !isEqualCollection(order, plan);
        }

        private static boolean otherOrderSources(SourceOrder.Order order, List<FundingEntry> plan) {
            if (order.getRule() == SourceOrder.Rule.WITHOUT_BORROWING) {
                var withoutDebt = plan.stream()
                        .filter(e -> !(e instanceof FundingEntry.Debt))
                        .toList();
                return !isEqualCollection(order.getSources(), withoutDebt);
            }
            return otherSources(order.getSources(), plan);
        }

        // Runs before validation: a shareholder, holding or freeze may still be missing, and ids aren't resolved.
        @SuppressWarnings("ConstantValue")
        private static boolean holdsShares(ProjectionRequest plan, SharesRolloverElection election) {
            var corporation = plan.getCorporations().stream()
                    .filter(c -> c != null && Objects.equals(c.getId(), election.getCorporationId()))
                    .findFirst()
                    .orElse(null);
            if (corporation == null) {
                return true;
            }
            String person = election.getPersonId().value();
            var shareClass = election.findShareClassId();
            if (shareClass.isEmpty()) {
                return corporation.findFreeze().stream()
                        .filter(f -> f.getShareholders() != null)
                        .flatMap(f -> f.getShareholders().stream())
                        .anyMatch(n -> n != null
                                && n.getHolderId() != null
                                && n.getHolderId().value().equals(person));
            }
            var holders = corporation.getShareholders();
            return holders != null
                    && holders.stream()
                            .filter(h -> h != null
                                    && h.getHolderId() != null
                                    && h.getHolderId().value().equals(person)
                                    && h.getHoldings() != null)
                            .flatMap(h -> h.getHoldings().stream())
                            .anyMatch(h -> h != null && Objects.equals(h.getShareClassId(), shareClass.get()));
        }

        // Ids aren't resolved before validation (matched by text).
        @SuppressWarnings("ConstantValue")
        private static boolean ownedByCorporations(ProjectionRequest plan, Corporation corporation) {
            var holders = corporation.getShareholders();
            return holders != null
                    && !holders.isEmpty()
                    && holders.stream()
                            .allMatch(h -> h != null
                                    && h.getHolderId() != null
                                    && plan.getCorporations().stream()
                                            .anyMatch(c -> c != null
                                                    && c.getId() != null
                                                    && c.getId()
                                                            .value()
                                                            .equals(h.getHolderId()
                                                                    .value())));
        }

        @SuppressWarnings("ConstantValue")
        private static @Nullable Problem problem(ProjectionRequest plan, @Nullable DecisionVariable variable) {
            return switch (variable) {
                case CppStartAge cpp
                when cpp.getPersonId() != null
                        && plan.findTaxpayer(cpp.getPersonId())
                                .flatMap(Taxpayer::findCpp)
                                .isEmpty() ->
                    Problem.builder()
                            .field("personId")
                            .message("must name a taxpayer with a CPP pension in the plan")
                            .build();
                case OasStartAge oas
                when oas.getPersonId() != null
                        && plan.findTaxpayer(oas.getPersonId())
                                .flatMap(Taxpayer::findOas)
                                .isEmpty() ->
                    Problem.builder()
                            .field("personId")
                            .message("must name a taxpayer with an OAS pension in the plan")
                            .build();
                case RetirementDate retirement
                when retirement.getPersonId() != null
                        && plan.findTaxpayer(retirement.getPersonId()).isEmpty() ->
                    Problem.builder()
                            .field("personId")
                            .message("must name a taxpayer in the plan")
                            .build();
                case PensionSplitShare split
                when split.getFromId() != null
                        && plan.findTaxpayer(split.getFromId()).isEmpty() ->
                    Problem.builder()
                            .field("fromId")
                            .message("must name a taxpayer in the plan")
                            .build();
                case FreezePayout payout
                when payout.getCorporationId() != null
                        && plan.getCorporations().stream()
                                .noneMatch(c -> Objects.equals(c.getId(), payout.getCorporationId())) ->
                    Problem.builder()
                            .field("corporationId")
                            .message("must name a corporation in the plan")
                            .build();
                case TrustAllocationChoice trustAllocation
                when trustAllocation.getTrustId() != null
                        && plan.getTrusts().stream()
                                .noneMatch(t -> Objects.equals(t.getId(), trustAllocation.getTrustId())) ->
                    Problem.builder()
                            .field("trustId")
                            .message("must name a trust in the plan")
                            .build();
                case IncomeAmount amount
                when amount.getIncomeId() != null
                        && plan.getIncomes().stream().noneMatch(i -> Objects.equals(i.getId(), amount.getIncomeId())) ->
                    Problem.builder()
                            .field("incomeId")
                            .message("must name an income in the plan")
                            .build();
                case IncomeEnd end
                when end.getIncomeId() != null
                        && plan.getIncomes().stream().noneMatch(i -> Objects.equals(i.getId(), end.getIncomeId())) ->
                    Problem.builder()
                            .field("incomeId")
                            .message("must name an income in the plan")
                            .build();
                case SalaryTargetChoice salary
                when salary.getIncomeId() != null
                        && plan.getIncomes().stream()
                                .noneMatch(i -> Objects.equals(i.getId(), salary.getIncomeId())
                                        && i.getType() == Income.Type.SALARY) ->
                    Problem.builder()
                            .field("incomeId")
                            .message("must name a salary in the plan")
                            .build();
                case SalaryDividendMix mix
                when mix.getSalaryIncomeId() != null
                        && plan.getIncomes().stream()
                                .noneMatch(i -> Objects.equals(i.getId(), mix.getSalaryIncomeId())
                                        && i.getType() == Income.Type.SALARY
                                        && i.findPayerId().isPresent()) ->
                    Problem.builder()
                            .field("salaryIncomeId")
                            .message("must name a corporate salary in the plan")
                            .build();
                case SalaryDividendMix mix
                when mix.findDividendIncomeId().isPresent()
                        && !matchingCorporateDividend(
                                plan,
                                mix.getSalaryIncomeId(),
                                mix.findDividendIncomeId().get()) ->
                    Problem.builder()
                            .field("dividendIncomeId")
                            .message("must name a dividend income from the same corporation to the same person")
                            .build();
                case LifeInsurance insurance
                when insurance.getPolicyId() != null
                        && plan.getLifeInsurance().stream()
                                .noneMatch(p -> Objects.equals(p.getId(), insurance.getPolicyId())) ->
                    Problem.builder()
                            .field("policyId")
                            .message("must name a life insurance policy in the plan")
                            .build();
                case PolicyAmount amount
                when amount.getPolicyId() != null
                        && plan.getLifeInsurance().stream()
                                .noneMatch(p -> Objects.equals(p.getId(), amount.getPolicyId())) ->
                    Problem.builder()
                            .field("policyId")
                            .message("must name a life insurance policy in the plan")
                            .build();
                case PolicyOwner owner
                when owner.getPolicyId() != null
                        && plan.getLifeInsurance().stream()
                                .noneMatch(p -> Objects.equals(p.getId(), owner.getPolicyId())) ->
                    Problem.builder()
                            .field("policyId")
                            .message("must name a life insurance policy in the plan")
                            .build();
                case PolicyOwner owner
                when owner.getOwners() != null
                        && owner.getOwners().stream()
                                .anyMatch(id -> id != null
                                        && plan.getTaxpayers().stream()
                                                .noneMatch(
                                                        t -> t.getId().value().equals(id.value()))
                                        && plan.getCorporations().stream()
                                                .noneMatch(
                                                        c -> c.getId().value().equals(id.value()))) ->
                    Problem.builder()
                            .field("owners")
                            .message("must name a taxpayer or a corporation in the plan")
                            .build();
                case IncomeFloor floor
                when floor.getTargetId() != null
                        && plan.getDrawdown() != null
                        && plan.getDrawdown().getIncomeTargets().stream()
                                .noneMatch(t -> Objects.equals(t.getId(), floor.getTargetId())
                                        && t.findGivenFloor().isPresent()) ->
                    Problem.builder()
                            .field("targetId")
                            .message("must name an income target with a floor in the plan")
                            .build();
                case IncomeCeiling ceiling
                when ceiling.getTargetId() != null
                        && plan.getDrawdown() != null
                        && plan.getDrawdown().getIncomeTargets().stream()
                                .noneMatch(t -> Objects.equals(t.getId(), ceiling.getTargetId())
                                        && t.findGivenCeiling().isPresent()) ->
                    Problem.builder()
                            .field("targetId")
                            .message("must name an income target with a ceiling in the plan")
                            .build();
                case RrspDeductionFloor deduction
                when deduction.getPersonId() != null
                        && plan.findTaxpayer(deduction.getPersonId()).isEmpty() ->
                    Problem.builder()
                            .field("personId")
                            .message("must name a taxpayer in the plan")
                            .build();
                case RrifConversion rrif
                when rrif.getAccountId() != null
                        && plan.getAccounts().stream()
                                .noneMatch(a -> Objects.equals(a.getId(), rrif.getAccountId()) && a.becomesRrif()) ->
                    Problem.builder()
                            .field("accountId")
                            .message("must name an RRSP in the plan")
                            .build();
                case LifConversion lif
                when lif.getAccountId() != null
                        && plan.getAccounts().stream()
                                .noneMatch(a -> Objects.equals(a.getId(), lif.getAccountId()) && a.lockedIn()) ->
                    Problem.builder()
                            .field("accountId")
                            .message("must name a LIRA in the plan")
                            .build();
                case LifUnlock unlock
                when unlock.getAccountId() != null
                        && plan.getAccounts().stream()
                                .noneMatch(a -> Objects.equals(a.getId(), unlock.getAccountId()) && a.lockedIn()) ->
                    Problem.builder()
                            .field("accountId")
                            .message("must name a LIRA in the plan")
                            .build();
                case SourceOrder order
                when order.getOrders() != null
                        && plan.getDrawdown() != null
                        && order.getOrders().stream()
                                .anyMatch(o -> o != null
                                        && otherOrderSources(
                                                o,
                                                plan.getDrawdown().findSources().orElse(List.of()))) ->
                    Problem.builder()
                            .field("orders")
                            .message("must list the plan's sources")
                            .build();
                case StrategyChoice strategy
                when strategy.getPresets() != null
                        && plan.getDrawdown() != null
                        && strategy.getPresets().stream()
                                .anyMatch(p -> p != null
                                        && otherSources(
                                                p.findSources().orElse(List.of()),
                                                plan.getDrawdown().findSources().orElse(List.of()))) ->
                    Problem.builder()
                            .field("presets")
                            .message("must list the plan's sources")
                            .build();
                case CorporationClosing closing
                when closing.getCorporationId() != null
                        && plan.getCorporations().stream()
                                .noneMatch(c -> Objects.equals(c.getId(), closing.getCorporationId())
                                        && ownedByCorporations(plan, c)) ->
                    Problem.builder()
                            .field("corporationId")
                            .message(
                                    "must name a corporation in the plan owned by its corporations (closing into people isn't modelled)")
                            .build();
                case GainsRealized gains
                when gains.getAccountId() != null
                        && Stream.concat(
                                        plan.getAccounts().stream(),
                                        plan.getCorporations().stream().flatMap(c -> c.getAccounts().stream()))
                                .noneMatch(a -> Objects.equals(a.getId(), gains.getAccountId()) && a.realizesGains()) ->
                    Problem.builder()
                            .field("accountId")
                            .message("must name a non-registered account in the plan, a person's or a corporation's")
                            .build();
                case EstateFreeze freeze
                when freeze.getCorporationId() != null
                        && plan.getCorporations().stream()
                                .noneMatch(c -> Objects.equals(c.getId(), freeze.getCorporationId())) ->
                    Problem.builder()
                            .field("corporationId")
                            .message("must name a corporation in the plan")
                            .build();
                case EstateFreeze freeze
                when freeze.getShareholders() != null
                        && freeze.getShareholders().stream()
                                .anyMatch(h -> h != null
                                        && h.getHolderId() != null
                                        && plan.findTaxpayer(PersonId.of(
                                                        h.getHolderId().value()))
                                                .isEmpty()
                                        && plan.findDependant(PersonId.of(
                                                        h.getHolderId().value()))
                                                .isEmpty()) ->
                    Problem.builder()
                            .field("shareholders")
                            .message("must name people in the plan")
                            .build();
                case SharesRolloverElection election
                when election.getCorporationId() != null
                        && plan.getCorporations().stream()
                                .noneMatch(c -> Objects.equals(c.getId(), election.getCorporationId())) ->
                    Problem.builder()
                            .field("corporationId")
                            .message("must name a corporation in the plan")
                            .build();
                case SharesRolloverElection election
                when election.getPersonId() != null
                        && plan.findTaxpayer(election.getPersonId()).isEmpty() ->
                    Problem.builder()
                            .field("personId")
                            .message("must name a taxpayer in the plan")
                            .build();
                case SharesRolloverElection election
                when election.getCorporationId() != null
                        && election.getPersonId() != null
                        && !holdsShares(plan, election) ->
                    Problem.builder()
                            .field("shareClassId")
                            .message(
                                    election.findShareClassId().isPresent()
                                            ? "must name a share class the taxpayer holds in the corporation"
                                            : "must name a share class the taxpayer holds in the corporation (leave out only for a freeze's new shares they hold)")
                            .build();
                case RespContribution resp
                when resp.getAccountId() != null
                        && plan.getAccounts().stream()
                                .noneMatch(a ->
                                        Objects.equals(a.getId(), resp.getAccountId()) && a instanceof RespAccount) ->
                    Problem.builder()
                            .field("accountId")
                            .message("must name an RESP in the plan")
                            .build();
                case RespEapDrawdown resp
                when resp.getAccountId() != null
                        && plan.getAccounts().stream()
                                .noneMatch(a ->
                                        Objects.equals(a.getId(), resp.getAccountId()) && a instanceof RespAccount) ->
                    Problem.builder()
                            .field("accountId")
                            .message("must name an RESP in the plan")
                            .build();
                case ChildGift gift
                when gift.getAccountId() != null
                        && plan.getAccounts().stream()
                                .noneMatch(a -> Objects.equals(a.getId(), gift.getAccountId())
                                        && !(a instanceof RespAccount)
                                        && a.findOwnerId()
                                                .flatMap(plan::findDependant)
                                                .filter(d -> d.getType() == Dependant.Type.CHILD)
                                                .isPresent()) ->
                    Problem.builder()
                            .field("accountId")
                            .message("must name a child dependant's account in the plan")
                            .build();
                case null -> null;
                // Each variable named, no default: a new one doesn't compile until it's checked here (or listed as
                // naming nothing in the plan).
                case CppStartAge _,
                        OasStartAge _,
                        IncomeFloor _,
                        IncomeCeiling _,
                        PensionSplitShare _,
                        EstateFreeze _,
                        FreezePayout _,
                        TrustAllocationChoice _,
                        RetirementDate _,
                        IncomeAmount _,
                        IncomeEnd _,
                        LifeInsurance _,
                        PolicyOwner _,
                        PolicyAmount _,
                        DrawdownSplit _,
                        CppSharing _,
                        RrspDeductionFloor _,
                        RrifConversion _,
                        LifConversion _,
                        LifUnlock _,
                        SourceOrder _,
                        StrategyChoice _,
                        CorporationClosing _,
                        GainsRealized _,
                        SalaryTargetChoice _,
                        SalaryDividendMix _,
                        SharesRolloverElection _,
                        RespContribution _,
                        RespEapDrawdown _,
                        ChildGift _ -> null;
            };
        }

        private static boolean matchingCorporateDividend(
                ProjectionRequest plan, IncomeId salaryId, IncomeId dividendId) {
            var salary = plan.getIncomes().stream()
                    .filter(i -> Objects.equals(i.getId(), salaryId))
                    .findFirst()
                    .orElse(null);
            var dividend = plan.getIncomes().stream()
                    .filter(i -> Objects.equals(i.getId(), dividendId) && i.getType() == Income.Type.DIVIDEND)
                    .findFirst()
                    .orElse(null);
            return salary != null
                    && dividend != null
                    && Objects.equals(salary.getPersonId(), dividend.getPersonId())
                    && salary.findPayerId().isPresent()
                    && Objects.equals(salary.findPayerId(), dividend.findPayerId());
        }
    }
}
