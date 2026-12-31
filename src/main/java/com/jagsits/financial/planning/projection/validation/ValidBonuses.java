package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.ContributionRoom;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * A salary's {@code bonusToId} names another salary of the same person, paid in cash and not a bonus itself, whose
 * employer pays the bonus with its pays (Income Tax Regulations s. 103(1), (2): "remuneration from the employer"): the
 * bonus's payer, province of employment and EI exemption are its salary's, so it names none of them (the projection
 * reads the salary's, Income.employment), nor a last pay of the year before, its salary's.
 */
@Documented
@Constraint(validatedBy = ValidBonuses.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ValidBonuses {

    String message() default "must be a salary of the same person";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidBonuses, ProjectionRequest> {

        private static final String EMPTY = "must be empty for a bonus";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var incomes = request.getIncomes();
            Set<AccountId> intoPlans = request.getAccounts().stream()
                    .filter(a -> a != null
                            && (a.lockedUntilRetirement()
                                    || a.findRoom()
                                            .filter(ContributionRoom::deductible)
                                            .isPresent()))
                    .map(Account::getId)
                    .collect(toSet());
            for (int i = 0; i < incomes.size(); i++) {
                var bonus = incomes.get(i);
                var to = bonus == null ? null : bonus.findBonusToId().orElse(null);
                if (to == null) {
                    continue;
                }
                int self = i;
                var salary = IntStream.range(0, incomes.size())
                        .filter(j -> j != self
                                && incomes.get(j) != null
                                && to.equals(incomes.get(j).getId()))
                        .mapToObj(incomes::get)
                        .findFirst()
                        .orElse(null);
                if (salary == null
                        || salary.getType() != Income.Type.SALARY
                        || !Objects.equals(salary.getPersonId(), bonus.getPersonId())) {
                    violations.at(violations.defaultMessage(), "incomes", i, "bonusToId");
                    continue;
                }
                if (salary.findBonusToId().isPresent()) {
                    violations.at("must not be a bonus itself", "incomes", i, "bonusToId");
                    continue;
                }
                if (salary.findToAccountId().filter(intoPlans::contains).isPresent()) {
                    violations.at("must be a salary paid in cash", "incomes", i, "bonusToId");
                    continue;
                }
                if (bonus.findPayerId().isPresent()) {
                    violations.at(EMPTY, "incomes", i, "payerId");
                }
                if (bonus.findProvinceOfEmployment().isPresent()) {
                    violations.at(EMPTY, "incomes", i, "provinceOfEmployment");
                }
                if (bonus.eiExempt()) {
                    violations.at(EMPTY, "incomes", i, "eiExempt");
                }
                if (bonus.deemedAtArmsLength()) {
                    violations.at(EMPTY, "incomes", i, "deemedAtArmsLength");
                }
                if (bonus.findLastPayLastYear().isPresent()) {
                    violations.at(EMPTY, "incomes", i, "lastPayLastYear");
                }
                if (!bonus.deductionsNotRecovered().isEmpty()) {
                    violations.at(EMPTY, "incomes", i, "deductionsNotRecovered");
                }
            }
            return violations.none();
        }
    }
}
