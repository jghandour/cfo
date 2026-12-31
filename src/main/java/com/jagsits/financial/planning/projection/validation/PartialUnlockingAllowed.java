package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.personal.registered.LockedInRules;
import com.jagsits.financial.planning.account.Account;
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
 * A locked-in account's withdrawal on a shortened life expectancy or non-residency only where its jurisdiction's law
 * lets part of the money out, by its rules (as the withdrawal limits calculator has them): elsewhere all of it comes
 * out.
 */
@Documented
@Constraint(validatedBy = PartialUnlockingAllowed.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface PartialUnlockingAllowed {

    String message() default "invalid partial unlocking";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<PartialUnlockingAllowed, ProjectionRequest> {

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
                var lif = switch (conversions.get(i)) {
                    case LifConversionRule rule -> rule;
                    case RrifConversionRule _ -> null;
                    case null -> null;
                };
                if (lif == null
                        || (lif.getShortenedLifeExpectancyWithdrawal() == null
                                && lif.getNonResidencyWithdrawal() == null)) {
                    continue;
                }
                var account = request.getAccounts().stream()
                        .filter(a -> Objects.equals(a.getId(), lif.getAccountId()))
                        .findFirst();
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
                if (lif.getShortenedLifeExpectancyWithdrawal() != null
                        && !rules.allowsPartOnShortenedLifeExpectancy(jurisdiction.get())) {
                    report(violations, jurisdiction.get().getTitle(), i, "shortenedLifeExpectancyWithdrawal");
                }
                if (lif.getNonResidencyWithdrawal() != null && !rules.allowsPartOnNonResidency(jurisdiction.get())) {
                    report(violations, jurisdiction.get().getTitle(), i, "nonResidencyWithdrawal");
                }
            }
            return violations.none();
        }

        private static void report(Violations violations, String jurisdiction, int i, String field) {
            violations
                    .parameter("jurisdiction", jurisdiction)
                    .at(
                            "must be empty: the law for {jurisdiction} lets all of the money out, not part",
                            "drawdown",
                            "conversions",
                            i,
                            field);
        }
    }
}
