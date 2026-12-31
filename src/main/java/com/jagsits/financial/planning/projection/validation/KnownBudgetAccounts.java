package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.ContributionRoom;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.budget.Expense;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Expenses' and transfers' account ids name accounts in the request: an expense's the household's (a carrying charge's
 * a non-registered one), a transfer's the
 * household's or a corporation's cash and investment accounts. A transfer's from and to differ and have the same owner
 * (money moves between owners only as pay, dividends or loan repayments), an expense or transfer moving a balance isn't
 * from a locked-in account, one moving TFSA or RRSP room goes into that kind of account, one moving a RRIF's minimum
 * is from an RRSP and one moving a LIF's minimum or maximum from a locked-in account.
 */
@Documented
@Constraint(validatedBy = KnownBudgetAccounts.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface KnownBudgetAccounts {

    String message() default "must be an account id";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownBudgetAccounts, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.getBudget() == null) {
                return true;
            }
            var householdById = new HashMap<AccountId, Account>();
            request.getAccounts().forEach(a -> householdById.put(a.getId(), a));
            Set<AccountId> accountIds = householdById.keySet();
            // A corporation's cash and investment accounts → the corporation; all corporate accounts for ownership
            // check.
            var corporate = new HashMap<AccountId, CorporationId>();
            var corporateAccounts = new HashMap<AccountId, Account>();
            var allCorporate = new HashMap<AccountId, CorporationId>();
            request.getCorporations()
                    .forEach(c -> c.getAccounts().forEach(a -> {
                        allCorporate.put(a.getId(), c.getId());
                        if (a.isAsset()) {
                            corporate.put(a.getId(), c.getId());
                            corporateAccounts.put(a.getId(), a);
                        }
                    }));
            var violations = new Violations(context);
            var expenses = request.getBudget().getExpenses();
            for (int i = 0; i < expenses.size(); i++) {
                var expense = expenses.get(i);
                if (expense.isInKind()) {
                    checkInKindFrom(expense, i, householdById, allCorporate, corporateAccounts, violations);
                } else if (expense.findFromAccountId()
                        .filter(from -> !accountIds.contains(from))
                        .isPresent()) {
                    violations.at(violations.defaultMessage(), "budget", "expenses", i, "fromAccountId");
                }
                if (expense.findGivenAmount()
                                .map(Object::getClass)
                                .filter(PlanAmount.Balance.class::equals)
                                .isPresent()
                        && expense.findFromAccountId().isPresent()
                        && request.getAccounts().stream()
                                .anyMatch(a -> expense.findFromAccountId().get().equals(a.getId()) && a.lockedIn())) {
                    violations.at(
                            "is not allowed from a locked-in account", "budget", "expenses", i, "amount", "_type");
                }
                var carryingChargeFor = expense.findCarryingChargeFor();
                if (carryingChargeFor.isPresent()) {
                    var account = request.getAccounts().stream()
                            .filter(a -> carryingChargeFor.get().equals(a.getId()))
                            .findFirst();
                    // An unknown one is reported on the id (@PlanReference).
                    if (account.isPresent() && !account.get().taxesGains()) {
                        violations.at(
                                "must be a non-registered account: carrying charges are deductible against income "
                                        + "it's taxed on",
                                "budget",
                                "expenses",
                                i,
                                "carryingChargeFor");
                    }
                }
            }
            var transfers = request.getBudget().getTransfers();
            for (int i = 0; i < transfers.size(); i++) {
                var from = transfers.get(i).findFromAccountId();
                var to = transfers.get(i).getToAccountId();
                // An unknown account is reported on its id (@PlanReference).
                boolean knownFrom = from.filter(id -> !accountIds.contains(id) && !corporate.containsKey(id))
                        .isEmpty();
                boolean knownTo = to != null && (accountIds.contains(to) || corporate.containsKey(to));
                if (knownTo && from.filter(to::equals).isPresent()) {
                    violations.at("must differ from fromAccountId", "budget", "transfers", i, "toAccountId");
                } else if (knownTo
                        && knownFrom
                        && from.isPresent()
                        && !from.map(corporate::get).equals(Optional.ofNullable(corporate.get(to)))) {
                    violations.at("must have the same owner as fromAccountId", "budget", "transfers", i, "toAccountId");
                }
                // A locked-in account gives only what the law lets it, never its balance. Which type a request named is
                // its class, as @AllowedAmountTypes reads it.
                var type = transfers.get(i).findGivenAmount().map(Object::getClass);
                if (type.filter(PlanAmount.Balance.class::equals).isPresent()
                        && from.isPresent()
                        && request.getAccounts().stream()
                                .anyMatch(a -> from.get().equals(a.getId()) && a.lockedIn())) {
                    violations.at(
                            "is not allowed from a locked-in account", "budget", "transfers", i, "amount", "_type");
                }
                // A LIF's minimum and maximum are a locked-in account's (a LIRA pays them once it's a LIF).
                if (type.filter(LIF_AMOUNTS::contains).isPresent()
                        && from.isPresent()
                        && request.getAccounts().stream()
                                .noneMatch(a -> from.get().equals(a.getId()) && a.lockedIn())) {
                    violations.at(
                            "is not allowed from an account that isn't locked in",
                            "budget",
                            "transfers",
                            i,
                            "amount",
                            "_type");
                }
                // RRSP room is a contributor's: it goes only into an RRSP (a spousal one for the spouse).
                if (type.filter(RRSP_ROOM::contains).isPresent()
                        && to != null
                        && request.getAccounts().stream().noneMatch(a -> to.equals(a.getId()) && isRrsp(a))) {
                    violations.at(
                            "is not allowed into an account that isn't an RRSP",
                            "budget",
                            "transfers",
                            i,
                            "amount",
                            "_type");
                }
                // A RRIF's minimum comes only from an RRSP that becomes one (not a locked-in account: LIF_MINIMUM).
                if (type.filter(PlanAmount.RrifMinimum.class::equals).isPresent()
                        && from.isPresent()
                        && request.getAccounts().stream()
                                .noneMatch(a -> from.get().equals(a.getId()) && isRrsp(a) && !a.lockedIn())) {
                    violations.at(
                            "is not allowed from an account that isn't an RRSP or RRIF",
                            "budget",
                            "transfers",
                            i,
                            "amount",
                            "_type");
                }
                // TFSA room is a TFSA holder's: it goes only into a TFSA.
                if (type.filter(PlanAmount.TfsaRoom.class::equals).isPresent()
                        && to != null
                        && request.getAccounts().stream().noneMatch(a -> to.equals(a.getId()) && isTfsa(a))) {
                    violations.at(
                            "is not allowed into an account that isn't a TFSA",
                            "budget",
                            "transfers",
                            i,
                            "amount",
                            "_type");
                }
                // FHSA room is an FHSA holder's: it goes only into an FHSA.
                if (type.filter(PlanAmount.FhsaRoom.class::equals).isPresent()
                        && to != null
                        && request.getAccounts().stream().noneMatch(a -> to.equals(a.getId()) && isFhsa(a))) {
                    violations.at(
                            "is not allowed into an account that isn't an FHSA",
                            "budget",
                            "transfers",
                            i,
                            "amount",
                            "_type");
                }
                // CESG maximum goes only into an RESP.
                if (type.filter(PlanAmount.CesgMaximum.class::equals).isPresent()
                        && to != null
                        && request.getAccounts().stream()
                                .noneMatch(a -> to.equals(a.getId())
                                        && a instanceof com.jagsits.financial.planning.account.RespAccount)) {
                    violations.at(
                            "is not allowed into an account that isn't an RESP",
                            "budget",
                            "transfers",
                            i,
                            "amount",
                            "_type");
                }
                // Child benefits go only into an account owned by a child dependant.
                if (type.filter(PlanAmount.ChildBenefits.class::equals).isPresent()
                        && to != null
                        && request.getAccounts().stream()
                                .noneMatch(a -> to.equals(a.getId())
                                        && a.findOwnerId()
                                                .flatMap(request::findDependant)
                                                .filter(d -> d.getType() == Dependant.Type.CHILD)
                                                .isPresent())) {
                    violations.at(
                            "is only allowed into an account owned by a child dependant",
                            "budget",
                            "transfers",
                            i,
                            "amount",
                            "_type");
                }
                // FHSA qualifying withdrawals come only from an FHSA into a non-FHSA account.
                if (transfers.get(i).isFhsaQualifyingWithdrawal()) {
                    if (from.isEmpty()
                            || request.getAccounts().stream()
                                    .noneMatch(a -> from.get().equals(a.getId()) && isFhsa(a))) {
                        violations.at(
                                "must be an FHSA when fhsaQualifyingWithdrawal is true",
                                "budget",
                                "transfers",
                                i,
                                "fromAccountId");
                    }
                    if (to != null
                            && (corporate.containsKey(to)
                                    || request.getAccounts().stream()
                                            .anyMatch(a -> to.equals(a.getId()) && isFhsa(a)))) {
                        violations.at(
                                "must not be a corporate or FHSA account when fhsaQualifyingWithdrawal is true",
                                "budget",
                                "transfers",
                                i,
                                "toAccountId");
                    }
                }
                // HBP and LLP withdrawals come from an RRSP (not a RRIF or other account) into a non-RRSP/RRIF account.
                if (transfers.get(i).findRrspWithdrawal().isPresent()) {
                    if (from.isEmpty()
                            || request.getAccounts().stream()
                                    .noneMatch(a -> from.get().equals(a.getId()) && a.becomesRrif())) {
                        violations.at(
                                "must be an RRSP when rrspWithdrawal is set",
                                "budget",
                                "transfers",
                                i,
                                "fromAccountId");
                    }
                    if (to != null
                            && (corporate.containsKey(to)
                                    || request.getAccounts().stream()
                                            .anyMatch(a -> to.equals(a.getId()) && (a.becomesRrif() || isRrsp(a))))) {
                        violations.at(
                                "must not be a corporate or RRSP account when rrspWithdrawal is set",
                                "budget",
                                "transfers",
                                i,
                                "toAccountId");
                    }
                }
            }
            return violations.none();
        }

        private static void checkInKindFrom(
                Expense e,
                int index,
                Map<AccountId, Account> householdById,
                Map<AccountId, CorporationId> allCorporate,
                Map<AccountId, Account> corporateAccounts,
                Violations violations) {
            var fromOpt = e.findFromAccountId();
            if (fromOpt.isEmpty()) {
                return;
            }
            AccountId from = fromOpt.get();
            var paidBy = e.findPaidBy().orElse(null);
            if (paidBy == null) {
                var household = householdById.get(from);
                if (household == null) {
                    violations.at(
                            allCorporate.containsKey(from)
                                    ? "must be a household non-registered account when paidBy is left out"
                                    : violations.defaultMessage(),
                            "budget",
                            "expenses",
                            index,
                            "fromAccountId");
                } else if (!(household instanceof NonRegisteredAccount)) {
                    violations.at(
                            "must be a non-registered account when inKind is true",
                            "budget",
                            "expenses",
                            index,
                            "fromAccountId");
                }
                return;
            }
            var payer = paidBy.getCorporationId();
            if (payer == null) {
                return;
            }
            var owner = allCorporate.get(from);
            var corpAccount = corporateAccounts.get(from);
            if (householdById.containsKey(from) || (owner != null && !owner.equals(payer))) {
                violations
                        .parameter("corporation", payer.value())
                        .at(
                                "must be a non-registered account of {corporation} when inKind is true",
                                "budget",
                                "expenses",
                                index,
                                "fromAccountId");
            } else if (owner == null) {
                violations.at(violations.defaultMessage(), "budget", "expenses", index, "fromAccountId");
            } else if (!(corpAccount instanceof NonRegisteredAccount)) {
                violations.at(
                        "must be a non-registered account when inKind is true",
                        "budget",
                        "expenses",
                        index,
                        "fromAccountId");
            }
        }

        private static final Set<Class<?>> LIF_AMOUNTS =
                Set.of(PlanAmount.LifMinimum.class, PlanAmount.LifMaximum.class);
        private static final Set<Class<?>> RRSP_ROOM = Set.of(PlanAmount.RrspRoom.class, PlanAmount.RrspNewRoom.class);

        private static boolean isRrsp(Account account) {
            return account.findRoom().filter(ContributionRoom::isRrsp).isPresent();
        }

        private static boolean isTfsa(Account account) {
            return account.findRoom().filter(ContributionRoom::isTfsa).isPresent();
        }

        private static boolean isFhsa(Account account) {
            return account.findRoom().filter(ContributionRoom::isFhsa).isPresent();
        }
    }
}
