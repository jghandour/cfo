package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import com.jagsits.financial.planning.trust.Trust;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import java.util.HashSet;
import java.util.stream.Stream;

/**
 * What each trust's opening gives it received on its shares of a corporation before the plan (s. 112(3.2), (3.3)) is of
 * a corporation of the plan whose shares it holds, directly or as a freeze's new holder, and given once. Reported on
 * {@code trusts[i].opening.dividendsOnTheShares[j].corporationId}. A gain at a s. 104(4) day before the plan is given
 * only where one fell before its first year (s. 112(3.3)(a)(iii)(B)).
 */
@Documented
@Constraint(validatedBy = OpeningTrustDividendsOnTheShares.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface OpeningTrustDividendsOnTheShares {

    String message() default "must be a corporation whose shares the trust holds";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<OpeningTrustDividendsOnTheShares, ProjectionRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var trusts = request.getTrusts();
            for (int i = 0; i < trusts.size(); i++) {
                var trust = trusts.get(i);
                if (trust.getId() == null || trust.getOpening() == null) {
                    continue;
                }
                var given = trust.getOpening().getDividendsOnTheShares();
                if (given == null) {
                    continue;
                }
                var seen = new HashSet<CorporationId>();
                for (int j = 0; j < given.size(); j++) {
                    var entry = given.get(j);
                    if (entry == null || entry.getCorporationId() == null) {
                        continue;
                    }
                    var id = entry.getCorporationId();
                    if (!seen.add(id)) {
                        violations.at(
                                "is given twice", "trusts", i, "opening", "dividendsOnTheShares", j, "corporationId");
                    } else if (!holds(request, trust.getId(), id)) {
                        violations.at(
                                violations.defaultMessage(),
                                "trusts",
                                i,
                                "opening",
                                "dividendsOnTheShares",
                                j,
                                "corporationId");
                    }
                    if (entry.findDeemedDispositionGainPerShare().isPresent() && !dayBefore(request, trust)) {
                        violations.at(
                                "must be left out: no s. 104(4) day before the plan",
                                "trusts",
                                i,
                                "opening",
                                "dividendsOnTheShares",
                                j,
                                "deemedDispositionGainPerShare");
                    }
                }
            }
            return violations.none();
        }

        /** Whether a s. 104(4) day fell before the plan's first year; where it can't be told, taken as one. */
        @SuppressWarnings("ConstantValue")
        private static boolean dayBefore(ProjectionRequest request, Trust trust) {
            if (request.findStartDate().isEmpty() || trust.getCreated() == null || trust.getTrustType() == null) {
                return true;
            }
            return trust.findLastDeemedDispositionDayBefore(Year.from(request.getStartDate()))
                    .isPresent();
        }

        @SuppressWarnings("ConstantValue")
        private static boolean holds(ProjectionRequest request, TrustId trustId, CorporationId id) {
            for (var corporation : request.getCorporations()) {
                if (!id.equals(corporation.getId())) {
                    continue;
                }
                boolean direct = corporation.getShareholders().stream().anyMatch(s -> trustId.equals(s.getHolderId()));
                boolean newShares = corporation.findFreeze().stream()
                        .flatMap(f -> f.getShareholders() == null ? Stream.of() : f.getShareholders().stream())
                        .anyMatch(s -> s != null && trustId.equals(s.getHolderId()));
                return direct || newShares;
            }
            return false;
        }
    }
}
