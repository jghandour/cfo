package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A corporation with a year end other than December 31 that has a freeze, or is held through a corporation of the plan
 * that has one, is refused: the freeze issues new shares to its subscribers (a dependant by default, a taxpayer or a
 * trust) and redeems the frozen ones, and either may give someone control, an acquisition of control (ITA s.
 * 251.2(2)(a)) ending its taxation year (s. 249(4)(a)), which the plan's corporations have none of. s. 256(7)(a)(i)(B)
 * spares an issue only to "a particular person who was related to the particular corporation" immediately before, and
 * (ii)(A) a redemption only where each who controls it after was so related; related to a corporation is a person
 * controlling it or related to one who does (s. 251(2)(b)). The rule doesn't work out who controls the corporation
 * before and after (the votes aren't weighed, its other holders may be outside the household), on which a subscriber's
 * being related to it turns even where they are the freezors' child, and a trust is connected to no one by blood,
 * marriage or adoption (s. 251(6)): so every freeze is refused, conservatively.
 */
@Documented
@Constraint(validatedBy = YearEndNoFreeze.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface YearEndNoFreeze {

    String message() default "a freeze's new shares or its redemptions could move control (ITA s. 249(4)): not covered";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<YearEndNoFreeze, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var corporations = request.getCorporations();
            var byId = new HashMap<CorporationId, Corporation>();
            for (var c : corporations) {
                if (c != null && c.getId() != null) {
                    byId.put(c.getId(), c);
                }
            }
            var violations = new Violations(context);
            for (int i = 0; i < corporations.size(); i++) {
                var corporation = corporations.get(i);
                if (corporation != null
                        && !yearEndsDecember31(corporation)
                        && frozen(corporation, byId, new HashSet<>())) {
                    violations.at(violations.defaultMessage(), "corporations", i, "taxYearEnd");
                }
            }
            return violations.none();
        }

        private static boolean yearEndsDecember31(Corporation corporation) {
            return corporation
                    .findTaxYearEnd()
                    .filter(end -> !TaxYear.isTheCalendarYears(end))
                    .isEmpty();
        }

        /** Whether it, or a corporation of the plan holding its shares, has a freeze. */
        @SuppressWarnings("ConstantValue")
        private static boolean frozen(
                @Nullable Corporation corporation, Map<CorporationId, Corporation> byId, Set<CorporationId> seen) {
            if (corporation == null || !seen.add(corporation.getId())) {
                return false;
            }
            if (corporation.findFreeze().isPresent()) {
                return true;
            }
            for (var shareholder : corporation.getShareholders()) {
                if (shareholder != null
                        && shareholder.getHolderId() != null
                        && shareholder
                                .getHolderId()
                                .findCorporation()
                                .filter(parent -> frozen(byId.get(parent), byId, seen))
                                .isPresent()) {
                    return true;
                }
            }
            return false;
        }
    }
}
