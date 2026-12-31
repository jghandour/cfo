package com.jagsits.financial.corporate.association;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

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
import org.jspecify.annotations.Nullable;

/**
 * Each period's trustees are a trust's of the request, each trust named once, and individuals of the request (s.
 * 104(1)), none the trust itself or another of its trusts; a corporate trustee isn't supported (docs/model/README.md,
 * Scope: s. 256(5)). The individual on whose death it arose
 * is one of the request's, whose relationships say whom they dealt with at arm's length (s. 256(4)(a)).
 */
@Documented
@Constraint(validatedBy = KnownTrustees.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface KnownTrustees {

    String message() default "must be an individual's id";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownTrustees, AssociationRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable AssociationRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var individuals = new HashSet<String>();
            if (request.getIndividuals() != null) {
                request.getIndividuals().stream()
                        .filter(i -> i != null && i.getId() != null)
                        .forEach(i -> individuals.add(i.getId().value()));
            }
            var trusts = new HashSet<String>();
            if (request.getTrusts() != null) {
                request.getTrusts().stream()
                        .filter(t -> t != null && t.getId() != null)
                        .forEach(t -> trusts.add(t.getId().value()));
            }
            var corporations = new HashSet<String>();
            if (request.getCorporations() != null) {
                request.getCorporations().stream()
                        .filter(c -> c != null && c.getId() != null)
                        .forEach(c -> corporations.add(c.getId().value()));
            }
            var violations = new Violations(context);
            for (int t = 0;
                    request.getTrusts() != null && t < request.getTrusts().size();
                    t++) {
                var trust = request.getTrusts().get(t);
                if (trust == null) {
                    continue;
                }
                var deceased = trust.findAroseOnDeathOf().map(PersonId::value);
                if (deceased.isPresent() && !individuals.contains(deceased.get())) {
                    violations.at("must be an individual's id", "trusts", t, "aroseOnDeathOf");
                }
            }
            for (int p = 0;
                    request.getPeriods() != null && p < request.getPeriods().size();
                    p++) {
                var period = request.getPeriods().get(p);
                if (period == null || period.getTrustees() == null) {
                    continue;
                }
                var named = new HashSet<String>();
                for (int k = 0; k < period.getTrustees().size(); k++) {
                    var of = period.getTrustees().get(k);
                    if (of == null) {
                        continue;
                    }
                    String trust =
                            of.getTrustId() == null ? null : of.getTrustId().value();
                    if (trust != null && !trusts.contains(trust)) {
                        violations.at("must be a trust's id", "periods", p, "trustees", k, "trustId");
                    } else if (trust != null && !named.add(trust)) {
                        violations.at("must name a trust once in a period", "periods", p, "trustees", k, "trustId");
                    }
                    var trustees = of.getTrusteeIds();
                    for (int i = 0; trustees != null && i < trustees.size(); i++) {
                        var trustee = trustees.get(i);
                        if (trustee == null) {
                            continue;
                        }
                        String id = trustee.value();
                        if (id.equals(trust)) {
                            violations.at("must not be the trust itself", "periods", p, "trustees", k, "trusteeIds", i);
                        } else if (trusts.contains(id)) {
                            violations.at(
                                    "must be an individual's id, not another trust's",
                                    "periods",
                                    p,
                                    "trustees",
                                    k,
                                    "trusteeIds",
                                    i);
                        } else if (corporations.contains(id)) {
                            violations.at(
                                    "must be an individual's id: a corporate trustee isn't supported (s. 256(5))",
                                    "periods",
                                    p,
                                    "trustees",
                                    k,
                                    "trusteeIds",
                                    i);
                        } else if (!individuals.contains(id)) {
                            violations.at("must be an individual's id", "periods", p, "trustees", k, "trusteeIds", i);
                        }
                    }
                }
            }
            return violations.none();
        }
    }
}
