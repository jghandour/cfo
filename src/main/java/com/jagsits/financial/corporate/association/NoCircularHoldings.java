package com.jagsits.financial.corporate.association;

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
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * No corporation holds shares of itself through others in a period, and no trust is its own beneficiary through
 * others: s. 256(1.2)(d)'s shares deemed owned through a holding corporation, or (f)'s through a trust, would go round
 * without end.
 */
@Documented
@Constraint(validatedBy = NoCircularHoldings.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface NoCircularHoldings {

    String message() default "corporations can't hold each other's shares in a circle";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<NoCircularHoldings, AssociationRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(@Nullable AssociationRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getPeriods() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            if (request.getTrusts() != null) {
                var beneficiaries = new HashMap<PartyId, Set<PartyId>>();
                for (var trust : request.getTrusts()) {
                    if (trust == null || trust.getId() == null || trust.getBeneficiaries() == null) {
                        continue;
                    }
                    for (var b : trust.getBeneficiaries()) {
                        if (b != null
                                && b.getId() != null
                                && b.getId().findTrust().isPresent()) {
                            beneficiaries
                                    .computeIfAbsent(trust.getId(), _ -> new HashSet<>())
                                    .add(b.getId());
                        }
                    }
                }
                if (beneficiaries.keySet().stream().anyMatch(t -> holds(t, t, beneficiaries, new HashSet<>()))) {
                    violations.at("a trust can't be its own beneficiary, directly or through other trusts", "trusts");
                }
            }
            for (int p = 0; p < request.getPeriods().size(); p++) {
                var period = request.getPeriods().get(p);
                if (period == null || period.getCorporations() == null) {
                    continue;
                }
                var holders = new HashMap<PartyId, Set<PartyId>>();
                for (var held : period.getCorporations()) {
                    if (held == null || held.getCorporationId() == null || held.getShareholders() == null) {
                        continue;
                    }
                    for (var holding : held.getShareholders()) {
                        if (holding != null && holding.getHolderId() != null) {
                            holding.getHolderId()
                                    .findCorporation()
                                    .ifPresent(holder -> holders.computeIfAbsent(
                                                    held.getCorporationId(), _ -> new HashSet<>())
                                            .add(holder));
                        }
                    }
                }
                if (holders.keySet().stream().anyMatch(c -> holds(c, c, holders, new HashSet<>()))) {
                    violations.at(context.getDefaultConstraintMessageTemplate(), "periods", p, "corporations");
                }
            }
            return violations.none();
        }

        private static boolean holds(
                PartyId held, PartyId target, Map<PartyId, Set<PartyId>> holders, Set<PartyId> seen) {
            for (var holder : holders.getOrDefault(held, Set.of())) {
                if (holder.equals(target) || (seen.add(holder) && holds(holder, target, holders, seen))) {
                    return true;
                }
            }
            return false;
        }
    }
}
