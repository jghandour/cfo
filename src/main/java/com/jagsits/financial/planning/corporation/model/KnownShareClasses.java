package com.jagsits.financial.planning.corporation.model;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.ShareClassId;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashSet;
import java.util.Set;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;

@Documented
@Constraint(validatedBy = KnownShareClasses.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface KnownShareClasses {

    String message() default "must be one of the corporation's share classes: {id}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownShareClasses, Corporation> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(Corporation corporation, ConstraintValidatorContext context) {
            if (corporation == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var hibernate = context.unwrap(HibernateConstraintValidatorContext.class);
            Set<ShareClassId> classes = new HashSet<>();
            corporation.getShareClasses().forEach(c -> classes.add(c.getId()));
            Set<ShareClassId> held = new HashSet<>();
            boolean valid = true;
            var shareholders = corporation.getShareholders();
            for (int i = 0; i < shareholders.size(); i++) {
                var holdings = shareholders.get(i).getHoldings();
                for (int j = 0; j < holdings.size(); j++) {
                    var id = holdings.get(j).getShareClassId();
                    if (id == null) {
                        continue;
                    }
                    if (!classes.contains(id)) {
                        valid = false;
                        hibernate
                                .addMessageParameter("id", id)
                                .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                                .addPropertyNode("shareholders")
                                .addPropertyNode("holdings")
                                .inIterable()
                                .atIndex(i)
                                .addPropertyNode("shareClassId")
                                .inIterable()
                                .atIndex(j)
                                .addConstraintViolation();
                    }
                    held.add(id);
                }
            }
            var dividends = corporation.getDividends();
            for (int i = 0; i < dividends.size(); i++) {
                var id = dividends.get(i).getShareClassId();
                if (id == null) {
                    continue;
                }
                String problem = !classes.contains(id)
                        ? context.getDefaultConstraintMessageTemplate()
                        : !held.contains(id) ? "share class {id} has no holders to pay" : null;
                if (problem != null) {
                    valid = false;
                    hibernate
                            .addMessageParameter("id", id)
                            .buildConstraintViolationWithTemplate(problem)
                            .addPropertyNode("dividends")
                            .addPropertyNode("shareClassId")
                            .inIterable()
                            .atIndex(i)
                            .addConstraintViolation();
                }
            }
            var transfers = corporation.getTransfers();
            for (int i = 0; i < transfers.size(); i++) {
                var id = transfers.get(i).getShareClassId();
                if (id != null && !classes.contains(id)) {
                    valid = false;
                    hibernate
                            .addMessageParameter("id", id)
                            .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                            .addPropertyNode("transfers")
                            .addPropertyNode("shareClassId")
                            .inIterable()
                            .atIndex(i)
                            .addConstraintViolation();
                }
            }
            return valid;
        }
    }
}
