package com.jagsits.financial.planning.projection.validation;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.BusinessId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.id.TrustId;
import jakarta.validation.ConstraintValidatorContext;
import java.util.Set;
import lombok.Builder;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

/**
 * The plan's ids by kind, gathered in one walk of the request before it is validated ({@code PlanNormalizer.validate}),
 * and given its validators as their payload ({@link #of(ConstraintValidatorContext)}), so a validator asks rather than
 * gathers its own. It runs before validation, so a list may still be missing or hold a null: that, and an entry without
 * an id, are left out, each its own violation.
 *
 * @param people every person's id, taxpayers and dependants
 * @param pledgeableAccounts household accounts that can secure a debt (non-registered and TFSA, ITA s. 146.2(4))
 * @param transferAccounts the household's accounts and the corporations' asset ones, a budget transfer's
 * @param estates each person's estate's id (TrustId.estateOf)
 */
@Builder
public record PlanIds(
        Set<PersonId> people,
        Set<PersonId> taxpayers,
        Set<PersonId> outsidePeople,
        Set<TrustId> estates,
        Set<CorporationId> corporations,
        Set<TrustId> trusts,
        Set<AccountId> accounts,
        Set<AccountId> nonRegisteredAccounts,
        Set<AccountId> pledgeableAccounts,
        Set<AccountId> transferAccounts,
        Set<PropertyId> properties,
        Set<BusinessId> businesses) {

    public PlanIds {
        people = Set.copyOf(people);
        taxpayers = Set.copyOf(taxpayers);
        outsidePeople = Set.copyOf(outsidePeople);
        estates = Set.copyOf(estates);
        corporations = Set.copyOf(corporations);
        trusts = Set.copyOf(trusts);
        accounts = Set.copyOf(accounts);
        nonRegisteredAccounts = Set.copyOf(nonRegisteredAccounts);
        pledgeableAccounts = Set.copyOf(pledgeableAccounts);
        transferAccounts = Set.copyOf(transferAccounts);
        properties = Set.copyOf(properties);
        businesses = businesses == null ? Set.of() : Set.copyOf(businesses);
    }

    /** The plan's ids, as {@code PlanNormalizer.validate} gives them to the plan's validators. */
    public static PlanIds of(ConstraintValidatorContext context) {
        return requireNonNull(
                context.unwrap(HibernateConstraintValidatorContext.class).getConstraintValidatorPayload(PlanIds.class),
                "a plan is validated by PlanNormalizer.validate, which gives its ids");
    }
}
