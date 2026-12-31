package com.jagsits.financial.personal.attribution;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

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
 * A trust keys every source its payouts are out of or none: with {@code payers}, each named once, every property,
 * earning and payout of a loan's beneficiary (unless it gives its two shares) names one of them, and a dividend received
 * names its property's or none; without them, nothing names a payer and every payout gives its shares.
 */
@Documented
@Constraint(validatedBy = KeyedSources.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface KeyedSources {

    /** Unused: each violation carries its own. */
    String message() default "";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<KeyedSources, SpousalAttributionRequest> {

        private static final String NOT_A_PAYER = "names none of the trust's payers";
        private static final String NO_PAYER = "names none of the trust's payers, which keys every source";
        private static final String UNKEYED = "names a payer, and the trust has none";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SpousalAttributionRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var trust = request.findTrust().orElse(null);
            Set<String> names = payers(trust, violations);
            boolean keyed = !names.isEmpty();
            var earnings = request.getEarnings();
            for (int k = 0; earnings != null && k < earnings.size(); k++) {
                var earned = earnings.get(k);
                if (earned != null) {
                    check(earned.findPayer().orElse(null), keyed, names, violations, "earnings", k, "payer");
                }
            }
            var property = trust == null ? null : trust.getLentOrTransferredProperty();
            for (int i = 0; property != null && i < property.size(); i++) {
                var p = property.get(i);
                if (p != null) {
                    contributed(p, i, keyed, names, violations);
                }
            }
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        private static Set<String> payers(
                SpousalAttributionRequest.@Nullable ThroughTrust trust, Violations violations) {
            var names = new HashSet<String>();
            var payers = trust == null ? null : trust.getPayers();
            for (int i = 0; payers != null && i < payers.size(); i++) {
                var payer = payers.get(i);
                if (payer != null && payer.getPayer() != null && !names.add(payer.getPayer())) {
                    violations.at("names a payer twice", "trust", "payers", i, "payer");
                }
            }
            return names;
        }

        @SuppressWarnings("ConstantValue")
        private static void contributed(
                SpousalAttributionRequest.Contributed p,
                int i,
                boolean keyed,
                Set<String> names,
                Violations violations) {
            String payer = p.findPayer().orElse(null);
            check(payer, keyed, names, violations, "trust", "lentOrTransferredProperty", i, "payer");
            received(p.getEligibleDividendsReceived(), "eligibleDividendsReceived", i, payer, violations);
            received(p.getNonEligibleDividendsReceived(), "nonEligibleDividendsReceived", i, payer, violations);
            var beneficiaries = p.findLoan()
                    .map(SpousalAttributionRequest.Loan::getBeneficiariesIncome)
                    .orElse(null);
            for (int j = 0; beneficiaries != null && j < beneficiaries.size(); j++) {
                var payouts = beneficiaries.get(j) == null
                        ? null
                        : beneficiaries.get(j).getPayouts();
                for (int k = 0; payouts != null && k < payouts.size(); k++) {
                    var payout = payouts.get(k);
                    if (payout == null) {
                        continue;
                    }
                    Object[] payoutAt = {
                        "trust", "lentOrTransferredProperty", i, "loan", "beneficiariesIncome", j, "payouts", k
                    };
                    String of = payout.findPayer().orElse(null);
                    if (payout.sharesLeftOut() && !keyed) {
                        violations.at(
                                "is left out, and the trust has no payers to work the payout's shares from",
                                at(payoutAt, "fromPropertyShare"));
                    } else if (of != null || payout.sharesLeftOut()) {
                        check(of, keyed, names, violations, at(payoutAt, "payer"));
                    }
                }
            }
        }

        private static Object[] at(Object[] path, String field) {
            var full = Arrays.copyOf(path, path.length + 1);
            full[path.length] = field;
            return full;
        }

        @SuppressWarnings("ConstantValue")
        private static void received(
                @Nullable List<SpousalAttributionRequest.DividendReceived> received,
                String kind,
                int i,
                @Nullable String payer,
                Violations violations) {
            for (int j = 0; received != null && j < received.size(); j++) {
                var dividend = received.get(j);
                String of = dividend == null ? null : dividend.findPayer().orElse(null);
                if (of != null && !Objects.equals(of, payer)) {
                    violations.at(
                            "names another payer than its property's",
                            "trust",
                            "lentOrTransferredProperty",
                            i,
                            kind,
                            j,
                            "payer");
                }
            }
        }

        private static void check(
                @Nullable String payer, boolean keyed, Set<String> names, Violations violations, Object... path) {
            if (!keyed) {
                if (payer != null) {
                    violations.at(UNKEYED, path);
                }
            } else if (payer == null) {
                violations.at(NO_PAYER, path);
            } else if (!names.contains(payer)) {
                violations.at(NOT_A_PAYER, path);
            }
        }
    }
}
