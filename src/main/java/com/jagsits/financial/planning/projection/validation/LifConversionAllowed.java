package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.registered.LockedInRules;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.household.drawdown.LifConversionRule;
import com.jagsits.financial.planning.household.drawdown.RrifConversionRule;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import java.util.Objects;
import lombok.RequiredArgsConstructor;

/**
 * A LIRA's LIF conversion at an age no earlier than its jurisdiction's rules allow (the withdrawal limits
 * calculator's earliest LIF year, from the same rules). An account that's already a LIF ignores it.
 */
@Documented
@Constraint(validatedBy = LifConversionAllowed.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface LifConversionAllowed {

    String message() default "invalid LIF conversion age";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<LifConversionAllowed, ProjectionRequest> {

        private final LockedInRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.getDrawdown() == null || request.findStartDate().isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            var conversions = request.getDrawdown().getConversions();
            for (int i = 0; i < conversions.size(); i++) {
                var rule = conversions.get(i);
                if (rule == null) {
                    continue;
                }
                var conversion = switch (rule) {
                    case LifConversionRule lif -> lif;
                    case RrifConversionRule _ -> null;
                };
                var age = conversion == null
                        ? null
                        : switch (conversion.getConverts()) {
                            case PlanDate.Age a -> a.getAge();
                            case null, default -> null;
                        };
                if (conversion == null || age == null) {
                    continue;
                }
                var account = request.getAccounts().stream()
                        .filter(a -> Objects.equals(a.getId(), conversion.getAccountId()))
                        .findFirst()
                        .filter(Account::becomesLif);
                var jurisdiction = account.flatMap(Account::findLockedInJurisdiction);
                var owner = account.flatMap(Account::findOwnerId)
                        .flatMap(request::findTaxpayer)
                        .filter(taxpayer -> taxpayer.getBirthDate() != null
                                // One born after the start year's first day is reported on the birth date.
                                && !taxpayer.getBirthDate()
                                        .isAfter(Year.from(request.getStartDate())
                                                .atDay(1)));
                if (jurisdiction.isEmpty() || owner.isEmpty()) {
                    continue;
                }
                int earliest = rules.lifEarliestAge(jurisdiction.get());
                if (age < earliest) {
                    violations
                            .parameter("earliest", earliest)
                            .parameter("jurisdiction", jurisdiction.get().name())
                            .at(
                                    "must be at least {earliest}: LIRAs under {jurisdiction} rules can't become LIFs any earlier",
                                    "drawdown",
                                    "conversions",
                                    i,
                                    "converts",
                                    "age");
                }
            }
            return violations.none();
        }
    }
}
