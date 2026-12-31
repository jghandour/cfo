package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static java.util.function.Function.identity;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.DebtId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.PropertyId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.common.AccountType;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.debt.CorporateDebt;
import com.jagsits.financial.planning.debt.Debt;
import com.jagsits.financial.planning.debt.DebtTerms;
import com.jagsits.financial.planning.household.drawdown.FundingEntry;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.property.Property;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Validates household and corporate debt references, rate/spread exclusivity, revolving-only LTV/credit-limit terms,
 * and dynamic-borrowing eligibility.
 */
@Documented
@Constraint(validatedBy = KnownDebtReferences.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface KnownDebtReferences {

    String message() default "must reference a known account";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownDebtReferences, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var ids = PlanIds.of(context);
            boolean hasPrimeRate = request.getAssumptions() != null
                    && request.getAssumptions().findPrimeRate().isPresent();
            Set<DebtId> drawnDebts = new HashSet<>();
            if (request.getDrawdown() != null) {
                for (var entry : request.getDrawdown().findSources().orElse(List.of())) {
                    if (entry instanceof FundingEntry.Debt d && d.getDebtId() != null) {
                        drawnDebts.add(d.getDebtId());
                    }
                }
            }
            List<Debt> debts = request.getDebts();
            if (debts != null && !debts.isEmpty()) {
                var pledgeable = ids.pledgeableAccounts();
                Map<AccountId, Account> householdAccounts = request.getAccounts() == null
                        ? Map.of()
                        : request.getAccounts().stream()
                                .filter(a -> a != null && a.getId() != null)
                                .collect(Collectors.toMap(Account::getId, identity(), (first, _) -> first));
                Set<PropertyId> householdProperties = propertyIds(request.getProperties());
                for (int i = 0; i < debts.size(); i++) {
                    var debt = debts.get(i);
                    if (debt == null) {
                        continue;
                    }
                    var coOwner = debt.findCoOwnerId();
                    if (coOwner.isPresent()
                            && ids.taxpayers().contains(coOwner.get())
                            && coOwner.get().equals(debt.getOwnerId())) {
                        violations.at("must be a different person than ownerId", "debts", i, "coOwnerId");
                    }
                    validateSecuredAccount(debt, i, ids, pledgeable, householdAccounts, violations);
                    if (debt.getType() == Debt.Type.MORTGAGE
                            && debt.findSecuredByPropertyId().isEmpty()) {
                        violations.at("a mortgage must name securedByPropertyId", "debts", i, "securedByPropertyId");
                    }
                    if (debt.findSecuredByPropertyId()
                            .filter(id -> ids.properties().contains(id) && !householdProperties.contains(id))
                            .isPresent()) {
                        violations.at("must be a household property id", "debts", i, "securedByPropertyId");
                    }
                    if (debt.findBorrowedToAcquirePropertyId()
                            .filter(id -> ids.properties().contains(id) && !householdProperties.contains(id))
                            .isPresent()) {
                        violations.at("must be a household property id", "debts", i, "borrowedToAcquirePropertyId");
                    }
                    if (debt.isInterestDeductible()
                            && debt.findBorrowedToAcquirePropertyId().isPresent()) {
                        violations.at(
                                "cannot be set beside borrowedToAcquirePropertyId", "debts", i, "interestDeductible");
                    }
                    boolean drawn = debt.getId() != null && drawnDebts.contains(debt.getId());
                    if (drawn && debt.isInterestDeductible()) {
                        violations.at(
                                "cannot be true for a debt drawn to fund household living expenses (ITA s. 20(1)(c)(i))",
                                "debts",
                                i,
                                "interestDeductible");
                    }
                    if (drawn && debt.findBorrowedToAcquirePropertyId().isPresent()) {
                        violations.at(
                                "cannot be set for a debt drawn to fund household expenses",
                                "debts",
                                i,
                                "borrowedToAcquirePropertyId");
                    }
                    validateTerms(debt, hasPrimeRate, drawn, violations, "debts", i);
                }
            }
            List<Corporation> corporations = request.getCorporations();
            if (corporations != null) {
                for (int i = 0; i < corporations.size(); i++) {
                    var c = corporations.get(i);
                    if (c == null || c.getDebts() == null || c.getDebts().isEmpty()) {
                        continue;
                    }
                    Set<AccountId> corpNonRegistered = c.getAccounts() == null
                            ? Set.of()
                            : c.getAccounts().stream()
                                    .filter(NonRegisteredAccount.class::isInstance)
                                    .map(Account::getId)
                                    .filter(Objects::nonNull)
                                    .collect(Collectors.toSet());
                    Set<PropertyId> corpProperties = propertyIds(c.getProperties());
                    List<CorporateDebt> corpDebts = c.getDebts();
                    for (int j = 0; j < corpDebts.size(); j++) {
                        var debt = corpDebts.get(j);
                        if (debt == null) {
                            continue;
                        }
                        if (debt.findSecuredByAccountId()
                                .filter(id -> !corpNonRegistered.contains(id))
                                .isPresent()) {
                            violations.at(
                                    "must be a non-registered account id of this corporation",
                                    "corporations",
                                    i,
                                    "debts",
                                    j,
                                    "securedByAccountId");
                        }
                        if (debt.getType() == Debt.Type.MORTGAGE
                                && debt.findSecuredByPropertyId().isEmpty()) {
                            violations.at(
                                    "a mortgage must name securedByPropertyId",
                                    "corporations",
                                    i,
                                    "debts",
                                    j,
                                    "securedByPropertyId");
                        }
                        if (debt.findSecuredByPropertyId()
                                .filter(id -> ids.properties().contains(id) && !corpProperties.contains(id))
                                .isPresent()) {
                            violations.at(
                                    "must be a property id of this corporation",
                                    "corporations",
                                    i,
                                    "debts",
                                    j,
                                    "securedByPropertyId");
                        }
                        if (debt.findBorrowedToAcquirePropertyId()
                                .filter(id -> ids.properties().contains(id) && !corpProperties.contains(id))
                                .isPresent()) {
                            violations.at(
                                    "must be a property id of this corporation",
                                    "corporations",
                                    i,
                                    "debts",
                                    j,
                                    "borrowedToAcquirePropertyId");
                        }
                        if (debt.isInterestDeductible()
                                && debt.findBorrowedToAcquirePropertyId().isPresent()) {
                            violations.at(
                                    "cannot be set beside borrowedToAcquirePropertyId",
                                    "corporations",
                                    i,
                                    "debts",
                                    j,
                                    "interestDeductible");
                        }
                        boolean drawn = debt.findDrawOrder().isPresent();
                        if (drawn && debt.getType() != null && !debt.getType().isRevolving()) {
                            violations.at(
                                    "only applies to revolving credit facilities",
                                    "corporations",
                                    i,
                                    "debts",
                                    j,
                                    "drawOrder");
                        }
                        if (drawn && debt.findBorrowedToAcquirePropertyId().isPresent()) {
                            violations.at(
                                    "cannot be set for a debt drawn to fund corporate cash flow",
                                    "corporations",
                                    i,
                                    "debts",
                                    j,
                                    "borrowedToAcquirePropertyId");
                        }
                        validateTerms(debt, hasPrimeRate, drawn, violations, "corporations", i, "debts", j);
                    }
                }
            }
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static Set<PropertyId> propertyIds(List<Property> properties) {
            if (properties == null || properties.isEmpty()) {
                return Set.of();
            }
            return properties.stream()
                    .filter(Objects::nonNull)
                    .map(Property::getId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
        }

        private static void validateTerms(
                DebtTerms debt, boolean hasPrimeRate, boolean drawn, Violations violations, Object... prefix) {
            boolean hasFixed = debt.findInterestRate().isPresent();
            boolean hasSpread = debt.findPrimeSpreadRate().isPresent();
            if (!hasFixed && !hasSpread) {
                at(violations, "must be set when primeSpreadRate is not set", prefix, "interestRate");
            } else if (hasFixed && hasSpread) {
                at(violations, "cannot be set beside interestRate", prefix, "primeSpreadRate");
            } else if (hasSpread && !hasPrimeRate) {
                at(violations, "requires assumptions.primeRate", prefix, "primeSpreadRate");
            }

            Debt.Type type = debt.getType();
            if (type == null) {
                return;
            }
            if (!type.isRevolving()) {
                if (debt.findCreditLimit().isPresent()) {
                    at(violations, "only applies to revolving credit facilities", prefix, "creditLimit");
                }
                if (debt.findMaxLtvRate().isPresent()) {
                    at(violations, "only applies to PLOC and HELOC facilities", prefix, "maxLtvRate");
                }
                if (debt.findMaintenanceLtvRate().isPresent()) {
                    at(violations, "only applies to portfolio lines of credit", prefix, "maintenanceLtvRate");
                }
                if (debt.findCombinedMaxLtvRate().isPresent()) {
                    at(violations, "only applies to HELOCs", prefix, "combinedMaxLtvRate");
                }
                if (debt.isCapitalizeInterest()) {
                    at(violations, "only applies to revolving credit facilities", prefix, "capitalizeInterest");
                }
                return;
            }

            if (debt.findMaxLtvRate().isPresent()) {
                if (type == Debt.Type.LINE_OF_CREDIT) {
                    at(violations, "only applies to PLOC and HELOC facilities", prefix, "maxLtvRate");
                } else if (type == Debt.Type.PORTFOLIO_LINE_OF_CREDIT
                        && debt.findSecuredByAccountId().isEmpty()) {
                    at(violations, "requires securedByAccountId", prefix, "maxLtvRate");
                } else if (type == Debt.Type.HELOC
                        && debt.findSecuredByPropertyId().isEmpty()) {
                    at(violations, "requires securedByPropertyId", prefix, "maxLtvRate");
                }
            }
            if (debt.findMaintenanceLtvRate().isPresent()) {
                if (type != Debt.Type.PORTFOLIO_LINE_OF_CREDIT) {
                    at(violations, "only applies to portfolio lines of credit", prefix, "maintenanceLtvRate");
                } else if (debt.findMaxLtvRate().isPresent()
                        && debt.findMaintenanceLtvRate()
                                        .get()
                                        .compareTo(debt.findMaxLtvRate().get())
                                < 0) {
                    at(violations, "must be at least maxLtvRate", prefix, "maintenanceLtvRate");
                }
            }
            if (debt.findCombinedMaxLtvRate().isPresent()) {
                if (type != Debt.Type.HELOC) {
                    at(violations, "only applies to HELOCs", prefix, "combinedMaxLtvRate");
                } else if (debt.findMaxLtvRate().isPresent()
                        && debt.findCombinedMaxLtvRate()
                                        .get()
                                        .compareTo(debt.findMaxLtvRate().get())
                                < 0) {
                    at(violations, "must be at least maxLtvRate", prefix, "combinedMaxLtvRate");
                }
            }
            if (drawn) {
                if (type == Debt.Type.LINE_OF_CREDIT && debt.findCreditLimit().isEmpty()) {
                    at(violations, "required when drawn dynamically", prefix, "creditLimit");
                } else if (type == Debt.Type.PORTFOLIO_LINE_OF_CREDIT) {
                    if (debt.findSecuredByAccountId().isEmpty()) {
                        at(violations, "required for a dynamically drawn PLOC", prefix, "securedByAccountId");
                    }
                    if (debt.findMaxLtvRate().isEmpty()) {
                        at(violations, "required for a dynamically drawn PLOC", prefix, "maxLtvRate");
                    }
                } else if (type == Debt.Type.HELOC) {
                    if (debt.findSecuredByPropertyId().isEmpty()) {
                        at(violations, "required for a dynamically drawn HELOC", prefix, "securedByPropertyId");
                    }
                    if (debt.findMaxLtvRate().isEmpty()) {
                        at(violations, "required for a dynamically drawn HELOC", prefix, "maxLtvRate");
                    }
                }
            }
        }

        @SuppressWarnings("ConstantValue")
        private static void validateSecuredAccount(
                Debt debt,
                int index,
                PlanIds ids,
                Set<AccountId> pledgeable,
                Map<AccountId, Account> householdAccounts,
                Violations violations) {
            var securedByAccountId = debt.findSecuredByAccountId();
            if (securedByAccountId.isEmpty()) {
                return;
            }
            AccountId accountId = securedByAccountId.get();
            Account account = householdAccounts.get(accountId);
            if (!pledgeable.contains(accountId)) {
                boolean dependantOwned = account != null
                        && account.pledgeable()
                        && (account.findOwnerId()
                                        .filter(o -> !ids.taxpayers().contains(o))
                                        .isPresent()
                                || account.findCoOwnerId()
                                        .filter(o -> !ids.taxpayers().contains(o))
                                        .isPresent());
                violations.at(
                        dependantOwned
                                ? "cannot be a dependant-owned account"
                                : "must be a non-registered or TFSA household account id",
                        "debts",
                        index,
                        "securedByAccountId");
                return;
            }
            if (account == null) {
                return;
            }
            if (account.getType() == AccountType.TFSA) {
                // ITA s. 146.2(4)(b) and s. 207.01(1) "advantage": only the TFSA's holder may pledge it as security,
                // and only for indebtedness solely of the holder (not another person's or a joint borrower's).
                PersonId holder = account.findOwnerId().orElse(null);
                if (holder != null
                        && (debt.findCoOwnerId().isPresent()
                                || (debt.getOwnerId() != null && !holder.equals(debt.getOwnerId())))) {
                    violations.at(
                            "a TFSA may only secure a debt owned solely by its holder (ITA s. 146.2(4)(b), s."
                                    + " 207.01(1))",
                            "debts",
                            index,
                            "securedByAccountId");
                }
                return;
            }
            if (debt.getOwnerId() != null && !sharesOwner(debt, account)) {
                violations.at("must belong to an owner of the debt", "debts", index, "securedByAccountId");
            }
        }

        @SuppressWarnings("ConstantValue")
        private static boolean sharesOwner(Debt debt, Account account) {
            PersonId debtOwner = debt.getOwnerId();
            if (debtOwner != null && isHolder(account, debtOwner)) {
                return true;
            }
            return debt.findCoOwnerId().filter(co -> isHolder(account, co)).isPresent();
        }

        private static boolean isHolder(Account account, PersonId personId) {
            return account.findOwnerId().filter(personId::equals).isPresent()
                    || account.findCoOwnerId().filter(personId::equals).isPresent();
        }

        private static void at(Violations violations, String message, Object[] prefix, String field) {
            Object[] path = new Object[prefix.length + 1];
            System.arraycopy(prefix, 0, path, 0, prefix.length);
            path[prefix.length] = field;
            violations.at(message, path);
        }
    }
}
