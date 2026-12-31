package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.tax.PensionSplitting;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.account.FhsaAccount;
import com.jagsits.financial.planning.account.GroupRrspAccount;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.account.RespAccount;
import com.jagsits.financial.planning.account.RrspAccount;
import com.jagsits.financial.planning.account.TfsaAccount;
import com.jagsits.financial.planning.budget.Expense;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.List;
import java.util.Optional;

/**
 * budget.ageBasisPersonId, every account's and property's ownerId and coOwnerId, every income's personId, every
 * income target's and stress case's personId, a fixed pension split's pensionerId and every expense's donor name a
 * person in the request.
 */
@Documented
@Constraint(validatedBy = KnownPersonReferences.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface KnownPersonReferences {

    String message() default "must be a person id";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownPersonReferences, ProjectionRequest> {

        @Override
        @SuppressWarnings({"ConstantValue", "OptionalOfNullableMisuse"})
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var message = violations.defaultMessage();

            var budget = request.getBudget();
            if (budget != null
                    && request.findTaxpayer(budget.getAgeBasisPersonId()).isEmpty()) {
                violations.at(message, "budget", "ageBasisPersonId");
            }
            var accounts = request.getAccounts();
            for (int i = 0; i < accounts.size(); i++) {
                var account = accounts.get(i);
                var ownerId = account.findOwnerId();
                boolean taxpayerOwner = ownerId.flatMap(request::findTaxpayer).isPresent();
                boolean dependantOwner = !taxpayerOwner
                        && ownerId.flatMap(request::findDependant).isPresent();
                boolean allowsDependant = account instanceof CashAccount
                        || account instanceof NonRegisteredAccount
                        || account instanceof TfsaAccount
                        || account instanceof FhsaAccount
                        || (account instanceof RrspAccount && !(account instanceof GroupRrspAccount));
                if (!taxpayerOwner && !(dependantOwner && allowsDependant)) {
                    violations.at(message, "accounts", i, "ownerId");
                }
                if (dependantOwner) {
                    if (account.findCoOwnerId().isPresent()) {
                        violations.at("a dependant's account cannot have a co-owner", "accounts", i, "coOwnerId");
                    }
                    if (account.isCashFlowAccount()) {
                        violations.at(
                                "a dependant's account cannot be the household cash-flow account",
                                "accounts",
                                i,
                                "cashFlowAccount");
                    }
                } else {
                    if (account.findCoOwnerId()
                            .filter(c -> request.findTaxpayer(c).isEmpty())
                            .isPresent()) {
                        violations.at(message, "accounts", i, "coOwnerId");
                    }
                    if (account.isRevocable()) {
                        violations.at("only applies to a dependant's account", "accounts", i, "revocable");
                    }
                }
                if (account instanceof RespAccount resp) {
                    var bens = resp.getBeneficiaryIds();
                    for (int j = 0; j < bens.size(); j++) {
                        var ben = request.findDependant(bens.get(j));
                        if (ben.isEmpty()) {
                            violations.at("must be a dependant id", "accounts", i, "beneficiaryIds", j);
                        } else if (ben.get().getType() != Dependant.Type.CHILD) {
                            violations.at("must be a child dependant id", "accounts", i, "beneficiaryIds", j);
                        }
                    }
                }
                if (account.findBeneficiaryId().isPresent()) {
                    var benId = account.findBeneficiaryId().get();
                    if (ownerId.filter(benId::equals).isPresent()) {
                        violations.at("must not be the account's owner", "accounts", i, "beneficiaryId");
                    } else if (request.findTaxpayer(benId).isEmpty()) {
                        var dep = request.findDependant(benId);
                        if (dep.isEmpty()) {
                            violations.at("must be a person or dependant id", "accounts", i, "beneficiaryId");
                        } else if (!(account instanceof FhsaAccount)
                                && dep.get().getType() != Dependant.Type.CHILD) {
                            violations.at("must be a spouse or child dependant id", "accounts", i, "beneficiaryId");
                        }
                    }
                }
            }
            if (Optional.ofNullable(request.getPensionIncomeSplitting())
                    .flatMap(PensionSplitting::findPensionerId)
                    .filter(id -> request.findTaxpayer(id).isEmpty())
                    .isPresent()) {
                violations.at(message, "pensionIncomeSplitting", "pensionerId");
            }
            var expenses = budget == null || budget.getExpenses() == null ? List.<Expense>of() : budget.getExpenses();
            for (int i = 0; i < expenses.size(); i++) {
                var expense = expenses.get(i);
                if (expense != null && expense.findForPersonId().isPresent()) {
                    var target = expense.findForPersonId().get();
                    var credit = expense.findCredit().orElse(null);
                    if (credit == Expense.Credit.MEDICAL_EXPENSE) {
                        var taxpayer = request.findTaxpayer(target);
                        var dependant = request.findDependant(target);
                        if (taxpayer.isEmpty() && dependant.isEmpty()) {
                            violations.at("must be a person or dependant id", "budget", "expenses", i, "forPersonId");
                        } else if (expense.getMedicalKind() != null
                                && expense.getMedicalKind().requiresDisabilityTaxCredit()) {
                            boolean disabled = taxpayer.map(t -> t.isDisabilityTaxCredit())
                                    .orElseGet(() -> dependant.orElseThrow().isDisabilityTaxCredit());
                            if (!disabled) {
                                violations.at(
                                        "requires the patient to be eligible for the disability tax credit (s. 118.2(2)(b), (b.1))",
                                        "budget",
                                        "expenses",
                                        i,
                                        "medicalKind");
                            }
                        }
                    } else if (credit == Expense.Credit.CHILD_CARE || expense.isSchoolCost()) {
                        var child = request.findDependant(target);
                        if (child.isEmpty()) {
                            violations.at("must be a dependant id", "budget", "expenses", i, "forPersonId");
                        } else if (child.get().getType() != Dependant.Type.CHILD) {
                            violations.at("must be a child dependant id", "budget", "expenses", i, "forPersonId");
                        }
                    }
                }
            }
            var incomes = request.getIncomes();
            if (incomes != null) {
                for (int i = 0; i < incomes.size(); i++) {
                    var income = incomes.get(i);
                    if (income == null) {
                        continue;
                    }
                    var personId = income.getPersonId();
                    boolean taxpayer = request.findTaxpayer(personId).isPresent();
                    boolean dependant =
                            !taxpayer && request.findDependant(personId).isPresent();
                    if (!taxpayer && !dependant) {
                        violations.at(message, "incomes", i, "personId");
                    } else if (dependant
                            && income.findPayerId()
                                    .filter(PlanIds.of(context).corporations()::contains)
                                    .isPresent()) {
                        String reason = income.getType() == Income.Type.DIVIDEND
                                ? "a dependant's corporate dividends must be declared on corporations[].dividends[]"
                                : "a dependant's income cannot be paid by a plan corporation";
                        violations.at(reason, "incomes", i, "payerId");
                    }
                }
            }
            var stressCases = request.getStressCases();
            for (int i = 0; i < stressCases.size(); i++) {
                var stressCase = stressCases.get(i);
                if (stressCase
                        .findPersonId()
                        .filter(id -> request.findTaxpayer(id).isEmpty())
                        .isPresent()) {
                    violations.at(message, "stressCases", i, "personId");
                }
            }
            return violations.none();
        }
    }
}
