package com.jagsits.financial.planning.optimization;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.IncomeTargetId;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.planning.household.drawdown.ConversionRule;
import com.jagsits.financial.planning.household.drawdown.IncomeTarget;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.projection.Decisions;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import lombok.Builder;

/**
 * An answer the projection takes in place of the plan's own, on its calendar or every year, or a plan field. Choice 0
 * is the plan's own; choices 1 to {@link #size()} are the values listed, in order (past them, a stepped variable's
 * values between: SteppedVariable).
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = CppStartAge.class, name = "CPP_START_AGE"),
    @JsonSubTypes.Type(value = OasStartAge.class, name = "OAS_START_AGE"),
    @JsonSubTypes.Type(value = PensionSplitShare.class, name = "PENSION_SPLIT_SHARE"),
    @JsonSubTypes.Type(value = EstateFreeze.class, name = "ESTATE_FREEZE"),
    @JsonSubTypes.Type(value = FreezePayout.class, name = "FREEZE_PAYOUT"),
    @JsonSubTypes.Type(value = RetirementDate.class, name = "RETIREMENT_DATE"),
    @JsonSubTypes.Type(value = IncomeAmount.class, name = "INCOME_AMOUNT"),
    @JsonSubTypes.Type(value = IncomeEnd.class, name = "INCOME_END"),
    @JsonSubTypes.Type(value = LifeInsurance.class, name = "LIFE_INSURANCE"),
    @JsonSubTypes.Type(value = PolicyOwner.class, name = "POLICY_OWNER"),
    @JsonSubTypes.Type(value = PolicyAmount.class, name = "POLICY_AMOUNT"),
    @JsonSubTypes.Type(value = DrawdownSplit.class, name = "DRAWDOWN_SPLIT"),
    @JsonSubTypes.Type(value = CppSharing.class, name = "CPP_SHARING"),
    @JsonSubTypes.Type(value = IncomeFloor.class, name = "INCOME_FLOOR"),
    @JsonSubTypes.Type(value = IncomeCeiling.class, name = "INCOME_CEILING"),
    @JsonSubTypes.Type(value = RrspDeductionFloor.class, name = "RRSP_DEDUCTION_FLOOR"),
    @JsonSubTypes.Type(value = RrifConversion.class, name = "RRIF_CONVERSION"),
    @JsonSubTypes.Type(value = LifConversion.class, name = "LIF_CONVERSION"),
    @JsonSubTypes.Type(value = LifUnlock.class, name = "LIF_UNLOCK"),
    @JsonSubTypes.Type(value = SourceOrder.class, name = "SOURCE_ORDER"),
    @JsonSubTypes.Type(value = StrategyChoice.class, name = "STRATEGY"),
    @JsonSubTypes.Type(value = CorporationClosing.class, name = "CORPORATION_CLOSING"),
    @JsonSubTypes.Type(value = GainsRealized.class, name = "GAINS_REALIZED"),
    @JsonSubTypes.Type(value = SalaryTargetChoice.class, name = "SALARY_TARGET"),
    @JsonSubTypes.Type(value = SalaryDividendMix.class, name = "SALARY_DIVIDEND_MIX"),
    @JsonSubTypes.Type(value = TrustAllocationChoice.class, name = "TRUST_ALLOCATION"),
    @JsonSubTypes.Type(value = SharesRolloverElection.class, name = "SHARES_ROLLOVER_ELECTION"),
    @JsonSubTypes.Type(value = RespContribution.class, name = "RESP_CONTRIBUTION"),
    @JsonSubTypes.Type(value = RespEapDrawdown.class, name = "RESP_EAP_DRAWDOWN"),
    @JsonSubTypes.Type(value = ChildGift.class, name = "CHILD_GIFT")
})
public sealed interface DecisionVariable
        permits CppStartAge,
                OasStartAge,
                SteppedVariable,
                EstateFreeze,
                FreezePayout,
                TrustAllocationChoice,
                RetirementDate,
                IncomeAmount,
                IncomeEnd,
                LifeInsurance,
                PolicyOwner,
                PolicyAmount,
                DrawdownSplit,
                CppSharing,
                RrspDeductionFloor,
                RrifConversion,
                LifConversion,
                LifUnlock,
                SourceOrder,
                StrategyChoice,
                CorporationClosing,
                GainsRealized,
                SalaryTargetChoice,
                RespContribution,
                RespEapDrawdown,
                ChildGift {

    int size();

    Variant apply(Variant variant, int choice);

    /**
     * The choice as it acts on the variant (every choice made): 0, the plan's own, where it changes nothing there, so
     * the search runs it once.
     */
    default int effective(Variant variant, int choice) {
        return choice;
    }

    /**
     * Whether a choice changes the plan (a new request) rather than only the decisions a run takes in place of its
     * rules; the decisions don't depend on the plan's changes, so a search makes those first.
     */
    default boolean changesPlan() {
        return true;
    }

    /**
     * Whether a search one variable at a time also starts from each of its choices, the others the plan's: a choice
     * that sets much of the plan at once (a named strategy), whose neighbours are worth a search of their own.
     */
    default boolean startsSearches() {
        return false;
    }

    DecisionVariable chosen(int choice);

    /** Itself where a search also tries values between those listed: none here. */
    default Optional<SteppedVariable> findStepped() {
        return Optional.empty();
    }

    /**
     * The choices a search can't make, as errors on this variable's fields: one the plan's start has already made, or
     * one the engine doesn't model; none for a choice made each year.
     *
     * @param calendar a variant's calendar, its decisions' answers in place of the plan's
     */
    default List<ValidationError> closedChoices(Variant base, Function<Variant, PlanCalendar> calendar) {
        return List.of();
    }

    /**
     * A plan as a search tries it: the request with its fields changed, and the decisions in place of its rules.
     *
     * @param startYear the plan's years, which no variable changes (they follow the start date and life expectancies)
     */
    @Builder(toBuilder = true)
    record Variant(ProjectionRequest plan, Decisions decisions, Year startYear, Year lastYear) {

        public Variant {
            requireNonNull(plan);
            requireNonNull(decisions);
            requireNonNull(startYear);
            requireNonNull(lastYear);
        }

        Variant withIncome(IncomeId id, UnaryOperator<Income> change) {
            return toBuilder()
                    .plan(plan.withIncomes(plan.getIncomes().stream()
                            .map(i -> i.getId().equals(id) ? change.apply(i) : i)
                            .toList()))
                    .build();
        }

        Variant withIncomeTarget(IncomeTargetId id, UnaryOperator<IncomeTarget> change) {
            var drawdown = plan.getDrawdown();
            return toBuilder()
                    .plan(plan.withDrawdown(drawdown.withIncomeTargets(drawdown.getIncomeTargets().stream()
                            .map(t -> t.getId().equals(id) ? change.apply(t) : t)
                            .toList())))
                    .build();
        }

        /** Or `added` as its rule when it has none. */
        Variant withConversion(AccountId id, UnaryOperator<ConversionRule> change, Supplier<ConversionRule> added) {
            var drawdown = plan.getDrawdown();
            var rules = drawdown.getConversions();
            var changed = rules.stream().anyMatch(r -> r.getAccountId().equals(id))
                    ? rules.stream()
                            .map(r -> r.getAccountId().equals(id) ? change.apply(r) : r)
                            .toList()
                    : Stream.concat(rules.stream(), Stream.of(added.get())).toList();
            return toBuilder()
                    .plan(plan.withDrawdown(drawdown.withConversions(changed)))
                    .build();
        }

        Variant withCalendar(UnaryOperator<Decisions.Calendar> change) {
            return toBuilder()
                    .decisions(decisions.toBuilder()
                            .calendar(change.apply(decisions.calendar()))
                            .build())
                    .build();
        }

        ProjectionRequest decided() {
            return decisions.decided(plan);
        }

        <T> Map<Year, T> everyYear(Function<Year, T> answer) {
            var years = new LinkedHashMap<Year, T>();
            Stream.iterate(startYear, y -> !y.isAfter(lastYear), y -> y.plusYears(1))
                    .forEach(y -> years.put(y, answer.apply(y)));
            return years;
        }
    }
}
