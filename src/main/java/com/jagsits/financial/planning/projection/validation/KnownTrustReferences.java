package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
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
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Each trust's beneficiaries are people or corporations in the request, each named once, a corporation with no
 * interestValue (a person's, for TOSI); its trustees the plan's people or its outsidePeople.
 */
@Documented
@Constraint(validatedBy = KnownTrustReferences.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface KnownTrustReferences {

    String message() default "must be a person id";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KnownTrustReferences, ProjectionRequest> {

        @Override
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var violations = new Violations(context);
            var ids = PlanIds.of(context);
            var personIds = ids.people();
            var outsideIds = ids.outsidePeople();
            var corporationIds = ids.corporations();
            var trusts = request.getTrusts();
            for (int i = 0; i < trusts.size(); i++) {
                var trust = trusts.get(i);
                contributions(request, trust, i, violations);
                newTrustees(trust, personIds, outsideIds, i, violations);
                Set<PartyId> named = new HashSet<>();
                for (int j = 0; j < trust.getBeneficiaries().size(); j++) {
                    var beneficiary = trust.getBeneficiaries().get(j);
                    if (beneficiary == null || beneficiary.getBeneficiaryId() == null) {
                        continue;
                    }
                    var id = beneficiary.getBeneficiaryId();
                    boolean known = id instanceof PersonId person
                            ? personIds.contains(person)
                            : id instanceof CorporationId corporation && corporationIds.contains(corporation);
                    String message = !known
                            ? "must be a person's or a corporation's id"
                            : !named.add(id) ? "is already a beneficiary" : null;
                    if (message != null) {
                        violations.at(message, "trusts", i, "beneficiaries", j, "beneficiaryId");
                    }
                    if (id instanceof CorporationId
                            && beneficiary.findInterestValue().isPresent()) {
                        violations.at(
                                "is a person's interest for TOSI (s. 120.4(1) \"related business\" (c)): a corporation"
                                        + " is no specified individual",
                                "trusts",
                                i,
                                "beneficiaries",
                                j,
                                "interestValue");
                    }
                }
            }
            return violations.none();
        }

        /** A new trustee is someone known, in place of the trustees named: there must be one, and none of them. */
        @SuppressWarnings("ConstantValue")
        private static void newTrustees(
                Trust trust, Set<PersonId> personIds, Set<PersonId> outsideIds, int i, Violations violations) {
            var appointed = trust.getNewTrusteeIds();
            var named = trust.getTrusteeIds();
            for (int j = 0; j < appointed.size(); j++) {
                var trustee = appointed.get(j);
                if (trustee == null) {
                    continue;
                }
                if (named.isEmpty()) {
                    violations.at(
                            "must replace a trustee: the trust names none in trusteeIds",
                            "trusts",
                            i,
                            "newTrusteeIds",
                            j);
                } else if (named.contains(trustee)) {
                    violations.at("must not be one of the trusteeIds it replaces", "trusts", i, "newTrusteeIds", j);
                } else if (!personIds.contains(trustee) && !outsideIds.contains(trustee)) {
                    violations.at("must be a person id or an outsidePeople id", "trusts", i, "newTrusteeIds", j);
                }
            }
        }

        /** A contributor is a taxpayer in the plan; the corporation one the trust holds shares of. */
        @SuppressWarnings("ConstantValue")
        private static void contributions(ProjectionRequest request, Trust trust, int i, Violations violations) {
            for (int j = 0; j < trust.getContributions().size(); j++) {
                var contribution = trust.getContributions().get(j);
                var corporationId = contribution.getCorporationId();
                if (corporationId == null) {
                    continue;
                }
                boolean held = request.getCorporations().stream()
                        .filter(c -> corporationId.equals(c.getId()))
                        .flatMap(c -> c.getShareholders().stream())
                        .anyMatch(h -> Objects.equals(h.getHolderId(), trust.getId()));
                if (!held) {
                    violations.at(
                            "must be a corporation the trust holds shares of",
                            "trusts",
                            i,
                            "contributions",
                            j,
                            "corporationId");
                }
            }
        }
    }
}
