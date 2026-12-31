package com.jagsits.financial.planning.trust;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/** A SHARES allocation names each of its people once, each a beneficiary with an income interest. */
@Documented
@Constraint(validatedBy = BeneficiariesWithShares.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface BeneficiariesWithShares {

    String message() default "must be a beneficiary of the trust with an income interest";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<BeneficiariesWithShares, Trust> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Trust trust, ConstraintValidatorContext context) {
            if (trust == null || trust.getBeneficiaries() == null || trust.getAllocation() == null) {
                return true;
            }
            var shares = trust.getAllocation().shares();
            Set<PartyId> withIncome = new HashSet<>();
            trust.getBeneficiaries().stream()
                    .filter(Objects::nonNull)
                    .filter(Trust.Beneficiary::isIncome)
                    .forEach(b -> withIncome.add(b.getBeneficiaryId()));
            Set<PartyId> named = new HashSet<>();
            var violations = new Violations(context);
            for (int i = 0; i < shares.size(); i++) {
                var share = shares.get(i);
                if (share == null || share.getBeneficiaryId() == null) {
                    continue;
                }
                String message = !withIncome.contains(share.getBeneficiaryId())
                        ? violations.defaultMessage()
                        : !named.add(share.getBeneficiaryId()) ? "is already given a share" : null;
                if (message != null) {
                    violations.at(message, "allocation", "shares", i, "beneficiaryId");
                }
            }
            return violations.none();
        }
    }
}
