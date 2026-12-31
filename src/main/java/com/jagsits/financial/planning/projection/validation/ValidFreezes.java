package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static org.apache.commons.collections4.CollectionUtils.isEmpty;

import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import java.util.Optional;

/**
 * A corporation's freeze: in the plan (its value given in the first year, which has no year before to value it at),
 * its new shares held by people in the plan, every shareholder's holdings entered (the value is shared by shares),
 * and a taxpayer holding growth shares to freeze.
 */
@Documented
@Constraint(validatedBy = ValidFreezes.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface ValidFreezes {

    String message() default "must be a person or a trust in the plan";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidFreezes, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            if (request.findStartDate().isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            Year start = Year.from(request.getStartDate());
            var corporations = request.getCorporations();
            for (int i = 0; i < corporations.size(); i++) {
                var c = corporations.get(i);
                var freeze = c == null ? Optional.<Corporation.Freeze>empty() : c.findFreeze();
                if (freeze.isEmpty()) {
                    continue;
                }
                var freezes = freeze.get().getFreezes();
                // A freeze at an event is dated with the calendar; only a date is checked here.
                var year = freezes == null
                        ? null
                        : freezes.findDate()
                                .map(Corporation.Freeze::effectiveYear)
                                .orElse(null);
                if (year != null && year.isBefore(start)) {
                    violations.at(
                            "must not be before the plan's start: enter a freeze already done as preferred shares",
                            "corporations",
                            i,
                            "freeze",
                            "freezes");
                } else if (start.equals(year) && freeze.get().findValue().isEmpty()) {
                    violations.at("must not be null in the plan's first year", "corporations", i, "freeze", "value");
                }
                var holders = freeze.get().getShareholders();
                if (holders.isEmpty()
                        && request.getPeople() != null
                        && request.getDependants().stream().noneMatch(d -> d.getType() == Dependant.Type.CHILD)) {
                    violations.at(
                            "must not be empty: with no dependants to take them by default, name who takes the new shares",
                            "corporations",
                            i,
                            "freeze",
                            "shareholders");
                }
                for (int j = 0; j < holders.size(); j++) {
                    PartyId holder =
                            holders.get(j) == null ? null : holders.get(j).getHolderId();
                    if (holder != null
                            && holder.findPerson()
                                    .filter(p -> request.findTaxpayer(p).isPresent()
                                            || request.findDependant(p).isPresent())
                                    .isEmpty()
                            && holder.findTrust().isEmpty()) {
                        violations.at(
                                violations.defaultMessage(),
                                "corporations",
                                i,
                                "freeze",
                                "shareholders",
                                j,
                                "holderId");
                    }
                }
                var shareholders = c.getShareholders();
                boolean holdingsEntered = true;
                for (int j = 0; j < shareholders.size(); j++) {
                    if (shareholders.get(j) != null
                            && isEmpty(shareholders.get(j).getHoldings())) {
                        violations.at(
                                "must not be empty when the corporation has a freeze",
                                "corporations",
                                i,
                                "shareholders",
                                j,
                                "holdings");
                        holdingsEntered = false;
                    }
                }
                if (holdingsEntered && !hasFreezor(request, c)) {
                    violations.at(
                            "needs a taxpayer in the plan holding growth shares (common, discretionary, or "
                                    + "preferred without a redemption value) to freeze",
                            "corporations",
                            i,
                            "freeze");
                }
            }
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static boolean hasFreezor(ProjectionRequest request, Corporation c) {
            return c.getShareholders().stream()
                    .anyMatch(h -> h != null
                            && h.getHolderId() != null
                            && h.getHolderId()
                                    .findPerson()
                                    .filter(p -> request.findTaxpayer(p).isPresent())
                                    .isPresent()
                            && h.getHoldings().stream()
                                    .anyMatch(holding -> holding != null
                                            && c.getShareClasses().stream()
                                                    .anyMatch(sc -> sc.getId().equals(holding.getShareClassId())
                                                            && sc.findFixedValue()
                                                                    .isEmpty())));
        }
    }
}
