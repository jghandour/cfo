package com.jagsits.financial.personal.shareholder;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.id.AdvanceId;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiPredicate;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Each advance's id is its own, and each repayment that names an advance names one of the request's, lent by the
 * repayment's day. A series' borrowing may be the one named: s. 15(2) includes a loan "received", and CRA Folio
 * S3-F1-C1 para. 1.81's "unless the facts clearly indicate otherwise" reaches it, so the repayment extinguishes it
 * first for s. 80.4(2)(d); for tax, where the borrowing adds nothing (Example 7), it goes to the oldest. A series'
 * repayment may name one too: it repays nothing for s. 15(2.6) and 20(1)(j), but extinguishes that loan first for s.
 * 80.4(2)(d).
 */
@Documented
@Constraint(validatedBy = AdvancesNamed.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface AdvancesNamed {

    String message() default "must name an advance";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<AdvancesNamed, ShareholderDebtRequest> {

        /** Why a repayment's {@code advanceId} is rejected. */
        public enum RepaymentProblem {
            UNKNOWN,
            NOT_LENT_BY_DAY
        }

        /**
         * What's wrong with the advances' ids and the repayments' names, each by its index: the request's, or a plan's (the
         * projection's validation).
         *
         * @param advances   indices whose id was given before
         * @param repayments indices whose advanceId names no loan of the shareholder's on the repayment's day
         */
        @Builder
        public record Problems(List<Integer> advances, Map<Integer, RepaymentProblem> repayments) {

            public Problems {
                advances = List.copyOf(advances);
                repayments = Maps.copyOf(repayments);
            }

            public boolean none() {
                return advances.isEmpty() && repayments.isEmpty();
            }

            /** Reports every problem onto {@code violations} under {@code prefix}. */
            public void report(Violations violations, Object... prefix) {
                for (int k : advances) {
                    violations.at("must be unique among the advances", path(prefix, "advances", k, "id"));
                }
                for (var e : repayments.entrySet()) {
                    String message = e.getValue() == RepaymentProblem.UNKNOWN
                            ? "must name one of the advances"
                            : "must name an advance lent by the repayment's day";
                    violations.at(message, path(prefix, "repayments", e.getKey(), "advanceId"));
                }
            }

            private static Object[] path(Object[] prefix, Object... tail) {
                var full = new Object[prefix.length + tail.length];
                System.arraycopy(prefix, 0, full, 0, prefix.length);
                System.arraycopy(tail, 0, full, prefix.length, tail.length);
                return full;
            }
        }

        /** The request's advances and repayments, their items and dates possibly missing (before validation). */
        public static Problems check(
                List<? extends ShareholderDebtRequest.@Nullable Advance> advances,
                List<? extends ShareholderDebtRequest.@Nullable Repayment> repayments) {
            return check(
                    advances,
                    a -> a.findId().orElse(null),
                    ShareholderDebtRequest.Advance::lentBy,
                    repayments,
                    r -> r.findAdvanceId().orElse(null),
                    ShareholderDebtRequest.Repayment::getDate);
        }

        /**
         * Advances and repayments of any shape (the request's, or a plan's account's), read through the given
         * accessors: their items and dates possibly missing (before validation).
         *
         * @param lentBy whether an advance is owed at the end of a day: lent by then, or owed at the start
         */
        @SuppressWarnings("ConstantValue")
        public static <A, R> Problems check(
                List<? extends @Nullable A> advances,
                Function<A, @Nullable AdvanceId> id,
                BiPredicate<A, LocalDate> lentBy,
                List<? extends @Nullable R> repayments,
                Function<R, @Nullable AdvanceId> advanceId,
                Function<R, @Nullable LocalDate> date) {
            var duplicates = new ArrayList<Integer>();
            var byId = new HashMap<AdvanceId, A>();
            for (int k = 0; k < advances.size(); k++) {
                var advance = advances.get(k);
                if (advance == null) {
                    continue;
                }
                var given = id.apply(advance);
                if (given == null) {
                    continue;
                }
                if (byId.containsKey(given)) {
                    duplicates.add(k);
                } else {
                    byId.put(given, advance);
                }
            }
            var named = new TreeMap<Integer, RepaymentProblem>();
            for (int k = 0; k < repayments.size(); k++) {
                var repayment = repayments.get(k);
                if (repayment == null) {
                    continue;
                }
                var names = advanceId.apply(repayment);
                if (names == null) {
                    continue;
                }
                A advance = byId.get(names);
                LocalDate day = date.apply(repayment);
                if (advance == null) {
                    named.put(k, RepaymentProblem.UNKNOWN);
                } else if (day != null && !lentBy.test(advance, day)) {
                    named.put(k, RepaymentProblem.NOT_LENT_BY_DAY);
                }
            }
            return Problems.builder().advances(duplicates).repayments(named).build();
        }

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(ShareholderDebtRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getAdvances() == null || request.getRepayments() == null) {
                return true;
            }
            var problems = check(request.getAdvances(), request.getRepayments());
            if (problems.none()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            problems.report(violations);
            return violations.none();
        }
    }
}
