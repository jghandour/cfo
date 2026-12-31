package com.jagsits.financial.planning.corporation.model;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashSet;

@Documented
@Constraint(validatedBy = KnownLoanShareholders.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface KnownLoanShareholders {

    String message() default "must be one of the corporation's shareholders who is a person";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownLoanShareholders, Corporation> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Corporation corporation, ConstraintValidatorContext context) {
            if (corporation == null || corporation.getAccounts() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var seen = new HashSet<PersonId>();
            var accounts = corporation.getAccounts();
            for (var loan : corporation.shareholderLoans()) {
                if (loan.getShareholderId() == null) {
                    continue;
                }
                int i = accounts.indexOf(loan);
                var holder = loan.getShareholderId();
                boolean shareholder =
                        corporation.getShareholders().stream().anyMatch(h -> holder.equals(h.getHolderId()));
                boolean corporateShareholder = !shareholder
                        && corporation.getShareholders().stream()
                                .anyMatch(h -> h != null
                                        && h.getHolderId() != null
                                        && h.getHolderId()
                                                .findCorporation()
                                                .map(CorporationId::value)
                                                .filter(holder.value()::equals)
                                                .isPresent());
                String problem = !shareholder
                        ? (corporateShareholder
                                ? "must be one of the corporation's shareholders who is a person;"
                                        + " for a loan between corporations, use interCorporateLoans"
                                : context.getDefaultConstraintMessageTemplate())
                        : !seen.add(holder) ? "already has a shareholder loan account in this corporation" : null;
                if (problem != null) {
                    violations.at(problem, "accounts", i, "shareholderId");
                }
            }
            return violations.none();
        }
    }
}
