package com.jagsits.financial.corporate.association;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Every id a period names is the request's: a holder an individual, a corporation or a trust, a share class the
 * corporation's, a corporation once a period; a trust's beneficiaries individuals, trusts or corporations, its contributors individuals. A corporation's holdings agree with its classes in ConsistentHoldings.
 */
@Documented
@Constraint(validatedBy = KnownParties.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface KnownParties {

    String message() default "must be an individual's or a corporation's id";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownParties, AssociationRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable AssociationRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getPeriods() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var individuals = new HashSet<PersonId>();
            if (request.getIndividuals() != null) {
                request.getIndividuals().stream().filter(Objects::nonNull).forEach(i -> individuals.add(i.getId()));
            }
            var corporations = new HashSet<CorporationId>();
            if (request.getCorporations() != null) {
                request.getCorporations().stream().filter(Objects::nonNull).forEach(c -> corporations.add(c.getId()));
            }
            var trusts = new HashSet<TrustId>();
            if (request.getTrusts() != null) {
                request.getTrusts().stream().filter(Objects::nonNull).forEach(t -> trusts.add(t.getId()));
            }
            var violations = new Violations(context);
            if (request.getTrusts() != null) {
                for (int t = 0; t < request.getTrusts().size(); t++) {
                    var trust = request.getTrusts().get(t);
                    if (trust == null) {
                        continue;
                    }
                    checkBeneficiaries(trust.getBeneficiaries(), individuals, corporations, trusts, violations, t);
                    checkIndividuals(trust.getContributorIds(), individuals, violations, "trusts", t, "contributorIds");
                }
            }
            if (request.getIndividuals() != null) {
                for (int i = 0; i < request.getIndividuals().size(); i++) {
                    var individual = request.getIndividuals().get(i);
                    if (individual == null) {
                        continue;
                    }
                    var parentIds = individual.getParentIds();
                    for (int j = 0; parentIds != null && j < parentIds.size(); j++) {
                        var parent = parentIds.get(j);
                        if (parent != null && !individuals.contains(parent)) {
                            violations.at("must be an individual's id", "individuals", i, "parentIds", j);
                        }
                    }
                    var managed = individual.getIndependentlyManagedCorporationIds();
                    for (int j = 0; managed != null && j < managed.size(); j++) {
                        var corporation = managed.get(j);
                        if (corporation != null && !corporations.contains(corporation)) {
                            violations.at(
                                    "must be a corporation's id",
                                    "individuals",
                                    i,
                                    "independentlyManagedCorporationIds",
                                    j);
                        }
                    }
                }
            }
            for (int p = 0; p < request.getPeriods().size(); p++) {
                var period = request.getPeriods().get(p);
                if (period == null) {
                    continue;
                }
                checkRelated(period, p, individuals, violations);
                checkSpouses(period, p, individuals, violations);
                checkHoldings(period, p, individuals, corporations, trusts, violations);
            }
            return violations.none();
        }

        private static void checkIndividuals(
                @Nullable List<PersonId> ids, Set<PersonId> individuals, Violations violations, Object... path) {
            if (ids == null) {
                return;
            }
            for (int i = 0; i < ids.size(); i++) {
                var id = ids.get(i);
                if (id != null && !individuals.contains(id)) {
                    var at = Arrays.copyOf(path, path.length + 1);
                    at[path.length] = i;
                    violations.at("must be an individual's id", at);
                }
            }
        }

        private static void checkBeneficiaries(
                @Nullable List<AssociationRequest.Trust.Beneficiary> beneficiaries,
                Set<PersonId> individuals,
                Set<CorporationId> corporations,
                Set<TrustId> trusts,
                Violations violations,
                int t) {
            if (beneficiaries == null) {
                return;
            }
            for (int b = 0; b < beneficiaries.size(); b++) {
                var beneficiary = beneficiaries.get(b);
                var id = beneficiary == null ? null : beneficiary.getId();
                boolean known = id != null
                        && (id.findPerson().filter(individuals::contains).isPresent()
                                || id.findTrust().filter(trusts::contains).isPresent()
                                || id.findCorporation()
                                        .filter(corporations::contains)
                                        .isPresent());
                if (id != null && !known) {
                    violations.at(
                            "must be an individual's, a trust's or a corporation's id",
                            "trusts",
                            t,
                            "beneficiaries",
                            b,
                            "id");
                }
            }
        }

        private static void checkRelated(
                AssociationRequest.Period period, int p, Set<PersonId> individuals, Violations violations) {
            if (period.getRelatedIndividuals() == null) {
                return;
            }
            for (int r = 0; r < period.getRelatedIndividuals().size(); r++) {
                var related = period.getRelatedIndividuals().get(r);
                if (related != null) {
                    checkIndividuals(
                            related.getPersonIds(),
                            individuals,
                            violations,
                            "periods",
                            p,
                            "relatedIndividuals",
                            r,
                            "personIds");
                }
            }
        }

        private static void checkSpouses(
                AssociationRequest.Period period, int p, Set<PersonId> individuals, Violations violations) {
            if (period.getSpouses() == null) {
                return;
            }
            for (int s = 0; s < period.getSpouses().size(); s++) {
                var pair = period.getSpouses().get(s);
                if (pair != null) {
                    checkIndividuals(
                            pair.getPersonIds(), individuals, violations, "periods", p, "spouses", s, "personIds");
                }
            }
        }

        private static void checkHoldings(
                AssociationRequest.Period period,
                int p,
                Set<PersonId> individuals,
                Set<CorporationId> corporations,
                Set<TrustId> trusts,
                Violations violations) {
            if (period.getCorporations() == null) {
                return;
            }
            var seen = new HashSet<CorporationId>();
            for (int c = 0; c < period.getCorporations().size(); c++) {
                var held = period.getCorporations().get(c);
                if (held == null || held.getCorporationId() == null) {
                    continue;
                }
                if (!corporations.contains(held.getCorporationId())) {
                    violations.at("must be a corporation's id", "periods", p, "corporations", c, "corporationId");
                } else if (!seen.add(held.getCorporationId())) {
                    violations.at("must be in a period once", "periods", p, "corporations", c, "corporationId");
                }
                if (held.getShareClasses() == null || held.getShareholders() == null) {
                    continue;
                }
                for (int h = 0; h < held.getShareholders().size(); h++) {
                    var holding = held.getShareholders().get(h);
                    var holder = holding == null ? null : holding.getHolderId();
                    boolean known = holder != null
                            && (holder.findPerson()
                                            .filter(individuals::contains)
                                            .isPresent()
                                    || holder.findCorporation()
                                            .filter(corporations::contains)
                                            .isPresent()
                                    || holder.findTrust()
                                            .filter(trusts::contains)
                                            .isPresent());
                    if (holder != null && !known) {
                        violations.at(
                                "must be an individual's, a corporation's or a trust's id",
                                "periods",
                                p,
                                "corporations",
                                c,
                                "shareholders",
                                h,
                                "holderId");
                    }
                }
            }
        }
    }
}
