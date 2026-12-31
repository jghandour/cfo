package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.trust.Trust;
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
 * A corporation with a year end other than December 31 held by a trust that rolls its shares out to its beneficiaries
 * (s. 107(2)), directly or through a corporation of the plan, is refused: a beneficiary taking control from the trust is
 * an acquisition of control (ITA s. 251.2(2)(a)) ending its taxation year (s. 249(4)(a)), which the plan's corporations
 * have none of. s. 256(7)(a)(i)(A) spares one who acquires from a person they are related to, but a trust is connected
 * to no one by blood, marriage or adoption (s. 251(6)); (B) one related to the corporation immediately before, which
 * turns on who controls it then (s. 251(2)(b)), the trust or its trustees, the votes not weighed; and no exception
 * names a distribution from a trust. So every such rollout is refused, conservatively.
 */
@Documented
@Constraint(validatedBy = YearEndNoRollout.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface YearEndNoRollout {

    String message() default "a trust's rollout could give a beneficiary control (ITA s. 249(4)): not covered";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<YearEndNoRollout, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var rollingOut = new HashSet<TrustId>();
            for (Trust trust : request.getTrusts()) {
                if (trust != null
                        && trust.getId() != null
                        && trust.findRollout().isPresent()) {
                    rollingOut.add(trust.getId());
                }
            }
            if (rollingOut.isEmpty()) {
                return true;
            }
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
                        && heldByRollingOut(corporation, rollingOut, byId, new HashSet<>())) {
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

        /** Whether one of those trusts holds its shares, directly or through a corporation of the plan. */
        @SuppressWarnings("ConstantValue")
        private static boolean heldByRollingOut(
                @Nullable Corporation corporation,
                Set<TrustId> rollingOut,
                Map<CorporationId, Corporation> byId,
                Set<CorporationId> seen) {
            if (corporation == null || !seen.add(corporation.getId())) {
                return false;
            }
            for (var shareholder : corporation.getShareholders()) {
                if (shareholder == null || shareholder.getHolderId() == null) {
                    continue;
                }
                var holder = shareholder.getHolderId();
                if (holder.findTrust().filter(rollingOut::contains).isPresent()
                        || holder.findCorporation()
                                .filter(parent -> heldByRollingOut(byId.get(parent), rollingOut, byId, seen))
                                .isPresent()) {
                    return true;
                }
            }
            return false;
        }
    }
}
