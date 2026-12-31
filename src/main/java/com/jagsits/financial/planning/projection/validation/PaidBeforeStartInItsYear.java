package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.investment.SlipsBeforeStart;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.ArrayList;
import java.util.List;

/**
 * What the plan gives as paid in the start year before the start (a person's net supplements so far, an account's slips
 * so far, the household's or a corporation's) is nil for a plan starting January 1: its year has no days before the
 * start.
 */
@Documented
@Constraint(validatedBy = PaidBeforeStartInItsYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface PaidBeforeStartInItsYear {

    String message() default "must be zero: the plan starts on January 1, so nothing was paid in its year before it";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PaidBeforeStartInItsYear, ProjectionRequest> {

        @Override
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.findStartDate().isEmpty() || request.getStartDate().getDayOfYear() > 1) {
                return true;
            }
            var violations = new Violations(context);
            slips(violations, context, request.getAccounts(), "accounts");
            var corporations = request.getCorporations();
            for (int c = 0; c < corporations.size(); c++) {
                slips(violations, context, corporations.get(c).getAccounts(), "corporations", c, "accounts");
            }
            var people = request.getPeople();
            for (int i = 0; i < people.size(); i++) {
                if (people.get(i) instanceof Taxpayer taxpayer
                        && taxpayer.getOpening() != null
                        && taxpayer.getOpening().getNetSupplementsPaidBeforeStart() != null
                        && taxpayer.getOpening()
                                .getNetSupplementsPaidBeforeStart()
                                .isPositive()) {
                    violations.at(
                            context.getDefaultConstraintMessageTemplate(),
                            "people",
                            i,
                            "opening",
                            "netSupplementsPaidBeforeStart");
                }
            }
            return violations.none();
        }

        private static void slips(
                Violations violations,
                ConstraintValidatorContext context,
                List<? extends Account> accounts,
                Object... at) {
            for (int i = 0; i < accounts.size(); i++) {
                var account = accounts.get(i);
                if (account.findSlipsBeforeStart().filter(SlipsBeforeStart::any).isPresent()) {
                    var path = new ArrayList<>(List.of(at));
                    path.addAll(
                            List.of(i, account instanceof CashAccount ? "interestBeforeStart" : "slipsBeforeStart"));
                    violations.at(context.getDefaultConstraintMessageTemplate(), path.toArray());
                }
            }
        }
    }
}
