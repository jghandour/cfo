package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toUnmodifiableSet;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.personal.benefit.cpp.CppPensionTables;
import com.jagsits.financial.personal.benefit.oas.OasRules;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.AccountNormalizer;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.budget.Budget;
import com.jagsits.financial.planning.budget.BudgetNormalizer;
import com.jagsits.financial.planning.budget.Expense;
import com.jagsits.financial.planning.common.Elements;
import com.jagsits.financial.planning.common.Normalized;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.CorporationNormalizer;
import com.jagsits.financial.planning.household.account.HouseholdAccountsNormalizer;
import com.jagsits.financial.planning.household.business.Business;
import com.jagsits.financial.planning.household.business.BusinessNormalizer;
import com.jagsits.financial.planning.household.drawdown.DrawdownNormalizer;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.household.income.IncomeNormalizer;
import com.jagsits.financial.planning.insurance.LifeInsuranceNormalizer;
import com.jagsits.financial.planning.person.*;
import com.jagsits.financial.planning.person.OutsidePerson;
import com.jagsits.financial.planning.person.Person;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.TaxpayerNormalizer.PensionDefaults;
import com.jagsits.financial.planning.person.TaxpayerNormalizer.ResidenceDefault;
import com.jagsits.financial.planning.projection.validation.PlanIds;
import com.jagsits.financial.planning.property.Property;
import com.jagsits.financial.planning.property.PropertyNormalizer;
import com.jagsits.financial.planning.trust.Trust;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.hibernate.validator.HibernateValidatorFactory;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
class DefaultPlanNormalizer implements PlanNormalizer {

    private final Clock clock;
    /** Validates a plan with its ids as the validators' payload ({@link PlanIds#of(ConstraintValidatorContext)}). */
    private final HibernateValidatorFactory validators;

    private final PropertyNormalizer properties;
    private final LifeInsuranceNormalizer lifeInsurance;
    private final BudgetNormalizer budget;
    private final BusinessNormalizer businesses;
    private final IncomeNormalizer incomes;
    private final TaxpayerNormalizer taxpayers;
    private final CppPensionTables cppPension;
    private final TablesUsed cppPensionTables;
    private final OasRules oasRules;
    private final RelationshipNormalizer relationships;
    private final CorporationNormalizer corporations;
    private final HouseholdAccountsNormalizer householdAccounts;
    private final AccountNormalizer accountDefaults;
    private final DrawdownNormalizer drawdown;
    /**
     * What an empty wage growth or shelter cost assumption is: inflation and the guidelines' spread.
     */
    private final ProjectionGuidelines guidelines;

    private final TablesUsed guidelinesTables;
    /**
     * In order: each reads what the ones before it filled in (the household's cash-flow account, the people's
     * provinces, the corporations').
     */
    private final List<NormalizationStep> steps = List.of(
            this::assumptions,
            this::householdAccounts,
            this::people,
            this::corporations,
            this::accountDefaults,
            this::relationships,
            this::drawdown,
            this::businesses,
            this::incomes,
            this::budget,
            this::properties,
            this::lifeInsurance);

    @Override
    public TablesUsed defaultsTablesUsed(ProjectionRequest entered, Year startYear) {
        var used = TablesUsed.NONE;
        var assumptions = entered.getAssumptions();
        if (assumptions.findWageGrowthRate().isEmpty()
                || assumptions.findShelterRate().isEmpty()) {
            used = used.plus(guidelinesTables);
        }
        for (var taxpayer : entered.getTaxpayers()) {
            if (taxpayer.findCpp().filter(cpp -> cpp.findStarts().isEmpty()).isPresent()) {
                used = used.plus(cppPensionTables);
            }
            if (taxpayer.findOas()
                    .filter(oas -> oas.findStarts().isEmpty()
                            || oas.findResidencyYears().isEmpty())
                    .isPresent()) {
                used = used.plus(oasRules.tablesUsed(startYear));
            }
        }
        return used;
    }

    @Override
    public void validate(ProjectionRequest request) {
        var resolved = resolve(request);
        var validator = validator(resolved);
        // A null entry in any of the plan's lists, nested ones too (a group sequence reaches the request's own alone):
        // reported before the validators that read the lists.
        InvalidRequestException.throwIfInvalid(validator, resolved, Elements.class);
        InvalidRequestException.throwIfInvalid(validator, resolved);
    }

    @Override
    public Validator validator(@Nullable ProjectionRequest plan) {
        return validators
                .usingContext()
                .constraintValidatorPayload(planIds(plan))
                .getValidator();
    }

    @Override
    public Normalized<ProjectionRequest> normalize(ProjectionRequest request) {
        return complete(resolve(request));
    }

    @Override
    public Budget added(ProjectionRequest normalized, List<Expense> expenses) {
        var cashFlowAccountId =
                CashAccount.getCashFlowAccount(normalized.getAccounts()).getId();
        return budget.normalize(
                normalized.getBudget().toBuilder()
                        .expenses(expenses)
                        .transfers(List.of())
                        .build(),
                normalized.getStartDate(),
                cashFlowAccountId,
                _ -> cashFlowAccountId,
                employs(normalized.getIncomes()));
    }

    private ProjectionRequest resolve(ProjectionRequest request) {
        return IdResolution.resolve(
                request.withStartDate(request.findStartDate().orElseGet(() -> LocalDate.now(clock))));
    }

    private Normalized<ProjectionRequest> complete(ProjectionRequest request) {
        var completion = new PlanCompletion(request);
        var plan = request;
        for (var step : steps) {
            plan = step.complete(plan, completion);
        }
        return Normalized.<ProjectionRequest>builder()
                .value(plan)
                .added(completion.added())
                .build();
    }

    private ProjectionRequest assumptions(ProjectionRequest plan, PlanCompletion completion) {
        var entered = plan.getAssumptions();
        Rate inflation = entered.getInflationRate();
        return plan.withAssumptions(entered.withWageGrowthRate(entered.findWageGrowthRate()
                        .orElse(inflation.plus(guidelines.getWageGrowthOverInflationRate())))
                .withShelterRate(
                        entered.findShelterRate().orElse(inflation.plus(guidelines.getShelterOverInflationRate())))
                .withIndexationRate(entered.findIndexationRate().orElse(inflation)));
    }

    private ProjectionRequest householdAccounts(ProjectionRequest plan, PlanCompletion completion) {
        var taxpayers = plan.getTaxpayers().stream().map(Taxpayer::getId).collect(toUnmodifiableSet());
        var accounts = completion.add(householdAccounts.normalize(
                plan.getAccounts(),
                plan.getTaxpayers().getFirst(),
                taxpayers,
                completion.taken(),
                completion.startYear()));
        completion.take(accounts.stream());
        return plan.withAccounts(accounts);
    }

    private ProjectionRequest people(ProjectionRequest plan, PlanCompletion completion) {
        Year startYear = completion.startYear();
        var pensions = PensionDefaults.builder()
                .cppStartAge(cppPension.getStandardAge())
                .oasStartAge(oasRules.earliestAge(startYear))
                .oasResidencyYears(oasRules.fullResidencyYears(startYear))
                .build();
        var people = new ArrayList<Person>();
        for (var person : plan.getPeople()) {
            switch (person) {
                case Taxpayer taxpayer ->
                    people.add(completion.add(taxpayers.normalize(
                            taxpayer,
                            pensions,
                            ResidenceDefault.builder()
                                    .province(spouseAtStart(plan, taxpayer)
                                            .flatMap(s -> s.findProvince(plan.getStartDate()))
                                            .orElse(Province.DEFAULT))
                                    .listed(completion.listed())
                                    .startYear(startYear)
                                    .build())));
                case Dependant dependant -> people.add(dependant);
            }
        }
        return plan.withPeople(List.copyOf(people));
    }

    private ProjectionRequest corporations(ProjectionRequest plan, PlanCompletion completion) {
        Year startYear = completion.startYear();
        var people = plan.getTaxpayers().stream().collect(toMap(Taxpayer::getId, t -> t.provinceIn(startYear)));
        var provinces =
                completion.add(corporations.provinces(plan.getCorporations(), people, completion.listed(), startYear));
        var dependants = plan.getDependants().stream()
                .filter(d -> d.getType() == Dependant.Type.CHILD)
                .map(Dependant::getId)
                .toList();
        var normalized = new ArrayList<Corporation>();
        for (var c : plan.getCorporations()) {
            var corporation = completion.add(corporations.normalize(
                    c, completion.taken(), plan.getStartDate(), getRequired(provinces, c.getId()), dependants));
            completion.take(corporation.getAccounts().stream());
            normalized.add(corporation.withAccounts(corporation.getAccounts().stream()
                    .map(a -> accountDefaults.normalize(a, plan.getAssumptions()))
                    .toList()));
        }
        return plan.withCorporations(List.copyOf(normalized));
    }

    private ProjectionRequest accountDefaults(ProjectionRequest plan, PlanCompletion completion) {
        return plan.withAccounts(plan.getAccounts().stream()
                .map(a -> accountDefaults.normalize(a, plan.getAssumptions()))
                .toList());
    }

    private ProjectionRequest relationships(ProjectionRequest plan, PlanCompletion completion) {
        return plan.withRelationships(
                plan.getRelationships().stream().map(relationships::normalize).toList());
    }

    private ProjectionRequest drawdown(ProjectionRequest plan, PlanCompletion completion) {
        var taxpayerAccounts = plan.getAccounts().stream()
                .filter(a -> a.findOwnerId().flatMap(plan::findTaxpayer).isPresent())
                .toList();
        return plan.withDrawdown(drawdown.normalize(plan.getDrawdown(), taxpayerAccounts));
    }

    private ProjectionRequest businesses(ProjectionRequest plan, PlanCompletion completion) {
        var cashFlowAccountId =
                CashAccount.getCashFlowAccount(plan.getAccounts()).getId();
        return plan.withBusinesses(plan.getBusinesses().stream()
                .map(b -> businesses.normalize(b, plan.getStartDate(), cashFlowAccountId))
                .toList());
    }

    private ProjectionRequest incomes(ProjectionRequest plan, PlanCompletion completion) {
        var cashFlowAccountId =
                CashAccount.getCashFlowAccount(plan.getAccounts()).getId();
        var payerProvinces =
                plan.getCorporations().stream().collect(toMap(Corporation::getId, Corporation::getProvince));
        return plan.withIncomes(plan.getIncomes().stream()
                .map(i -> incomes.normalize(
                        i,
                        completion.startYear(),
                        cashFlowAccountId,
                        payerProvinces,
                        plan.findDependant(i.getPersonId()).isPresent()))
                .toList());
    }

    private ProjectionRequest budget(ProjectionRequest plan, PlanCompletion completion) {
        var cashFlowAccountId =
                CashAccount.getCashFlowAccount(plan.getAccounts()).getId();
        var corporateCashFlowAccounts = new HashMap<AccountId, AccountId>();
        plan.getCorporations().forEach(c -> {
            var corporateCashFlowAccountId =
                    CashAccount.getCashFlowAccount(c.getAccounts()).getId();
            c.getAccounts().forEach(a -> corporateCashFlowAccounts.put(a.getId(), corporateCashFlowAccountId));
        });
        return plan.withBudget(budget.normalize(
                plan.getBudget(),
                plan.getStartDate(),
                cashFlowAccountId,
                to -> corporateCashFlowAccounts.getOrDefault(to, cashFlowAccountId),
                employs(plan.getIncomes())));
    }

    private ProjectionRequest properties(ProjectionRequest plan, PlanCompletion completion) {
        var assumptions = plan.getAssumptions();
        return plan.withProperties(plan.getProperties().stream()
                        .map(p -> properties.normalize(p, assumptions))
                        .toList())
                .withCorporations(plan.getCorporations().stream()
                        .map(c -> c.getProperties().isEmpty()
                                ? c
                                : c.withProperties(c.getProperties().stream()
                                        .map(p -> properties.normalize(p, assumptions))
                                        .toList()))
                        .toList());
    }

    private ProjectionRequest lifeInsurance(ProjectionRequest plan, PlanCompletion completion) {
        return plan.withLifeInsurance(plan.getLifeInsurance().stream()
                .map(policy -> completion.add(lifeInsurance.normalize(policy, completion.startYear())))
                .toList());
    }

    private static BiPredicate<CorporationId, PersonId> employs(List<Income> incomes) {
        return (corporation, person) -> incomes.stream()
                .anyMatch(i -> i.getType() == Income.Type.SALARY
                        && i.getPersonId().equals(person)
                        && i.findPayerId().filter(corporation::equals).isPresent());
    }

    private static Optional<Taxpayer> spouseAtStart(ProjectionRequest request, Taxpayer taxpayer) {
        LocalDate start = request.getStartDate();
        return request.getRelationships().stream()
                .flatMap(r -> Relationship.findUnion(r).stream())
                .filter(u -> u.getPersonIds().contains(taxpayer.getId()))
                .filter(u -> u.findStartDate().filter(start::isBefore).isEmpty()
                        && u.findEndDate().filter(e -> !e.isAfter(start)).isEmpty())
                .flatMap(u -> u.getPersonIds().stream().filter(id -> !id.equals(taxpayer.getId())))
                .flatMap(id ->
                        request.getTaxpayers().stream().filter(t -> t.getId().equals(id)))
                .findFirst();
    }

    /**
     * The plan's ids, gathered before validation: a missing list, a null entry and an entry without an id are left out,
     * each its own violation.
     */
    private static PlanIds planIds(@Nullable ProjectionRequest request) {
        if (request == null) {
            return PlanIds.builder()
                    .people(Set.of())
                    .taxpayers(Set.of())
                    .outsidePeople(Set.of())
                    .estates(Set.of())
                    .corporations(Set.of())
                    .businesses(Set.of())
                    .trusts(Set.of())
                    .accounts(Set.of())
                    .nonRegisteredAccounts(Set.of())
                    .pledgeableAccounts(Set.of())
                    .transferAccounts(Set.of())
                    .properties(Set.of())
                    .build();
        }
        var people = nonNull(request.getPeople(), Person::getId);
        var taxpayers = nonNull(request.getTaxpayers(), Taxpayer::getId);
        return PlanIds.builder()
                .people(people)
                .taxpayers(taxpayers)
                .outsidePeople(nonNull(request.getOutsidePeople(), OutsidePerson::getId))
                .estates(people.stream().map(TrustId::estateOf).collect(toUnmodifiableSet()))
                .corporations(nonNull(request.getCorporations(), Corporation::getId))
                .businesses(nonNull(request.getBusinesses(), Business::getId))
                .trusts(nonNull(request.getTrusts(), Trust::getId))
                .accounts(nonNull(request.getAccounts(), Account::getId))
                .nonRegisteredAccounts(nonNull(
                        request.getAccounts() == null
                                ? null
                                : request.getAccounts().stream()
                                        .filter(NonRegisteredAccount.class::isInstance)
                                        .toList(),
                        Account::getId))
                .pledgeableAccounts(nonNull(
                        request.getAccounts() == null
                                ? null
                                : request.getAccounts().stream()
                                        .filter(a -> a != null
                                                && a.pledgeable()
                                                && a.findOwnerId()
                                                        .filter(taxpayers::contains)
                                                        .isPresent()
                                                && a.findCoOwnerId()
                                                        .map(taxpayers::contains)
                                                        .orElse(true))
                                        .toList(),
                        Account::getId))
                .transferAccounts(transferAccounts(request))
                .properties(allProperties(request))
                .build();
    }

    /** Household and corporate property ids. */
    @SuppressWarnings("ConstantValue")
    private static Set<PropertyId> allProperties(ProjectionRequest request) {
        var ids = new HashSet<>(nonNull(request.getProperties(), Property::getId));
        if (request.getCorporations() != null) {
            for (var corporation : request.getCorporations()) {
                if (corporation != null) {
                    ids.addAll(nonNull(corporation.getProperties(), Property::getId));
                }
            }
        }
        return Set.copyOf(ids);
    }

    /** The household's accounts and each corporation's asset accounts. */
    @SuppressWarnings("ConstantValue")
    private static Set<AccountId> transferAccounts(ProjectionRequest request) {
        var ids = new HashSet<>(nonNull(request.getAccounts(), Account::getId));
        if (request.getCorporations() != null) {
            for (var corporation : request.getCorporations()) {
                if (corporation != null) {
                    ids.addAll(nonNull(
                            corporation.getAccounts() == null
                                    ? null
                                    : corporation.getAccounts().stream()
                                            .filter(a -> a != null && a.isAsset())
                                            .toList(),
                            Account::getId));
                }
            }
        }
        return Set.copyOf(ids);
    }

    @SuppressWarnings("ConstantValue")
    private static <T, I> Set<I> nonNull(@Nullable List<T> entries, Function<T, @Nullable I> id) {
        return entries == null
                ? Set.of()
                : entries.stream()
                        .filter(Objects::nonNull)
                        .map(id)
                        .filter(Objects::nonNull)
                        .collect(toUnmodifiableSet());
    }
}
