package com.jagsits.financial.common;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.validation.MonthsInOrder;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.constraints.NotNull;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** From the beginning of {@code from} to the end of {@code to}; to left out: with no end. */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@MonthsInOrder
public class MonthPeriod implements MonthsInOrder.Run {

    @NotNull
    YearMonth from;

    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    YearMonth to;

    @Override
    public Optional<YearMonth> findTo() {
        return Optional.ofNullable(to);
    }

    public boolean covers(YearMonth month) {
        return !month.isBefore(from) && (to == null || !month.isAfter(to));
    }

    /** Read each month for each child: an indexed loop, so nothing is allocated, not even an iterator. */
    public static boolean anyCovers(List<MonthPeriod> periods, YearMonth month) {
        for (int i = 0; i < periods.size(); i++) {
            if (periods.get(i).covers(month)) {
                return true;
            }
        }
        return false;
    }

    /** The runs of consecutive months among {@code months}, in order; one reaching {@code last} is left open. */
    public static List<MonthPeriod> runsOf(List<YearMonth> months, YearMonth last) {
        if (months.isEmpty()) {
            return List.of();
        }
        var runs = new ArrayList<MonthPeriod>();
        int start = 0;
        for (int i = 0; i < months.size(); i++) {
            boolean ends = i + 1 == months.size()
                    || !months.get(i + 1).equals(months.get(i).plusMonths(1));
            if (ends) {
                runs.add(MonthPeriod.builder()
                        .from(months.get(start))
                        .to(months.get(i).equals(last) ? null : months.get(i))
                        .build());
                start = i + 1;
            }
        }
        return runs;
    }

    /** A child's runs of months: those its parent is its eligible individual in (none: every month), and shared ones. */
    public interface Custody {

        List<MonthPeriod> getEligible();

        List<MonthPeriod> getSharedCustody();
    }

    /**
     * Each shared run in months the parent is the child's eligible individual, where those are given: a shared-custody
     * parent is one of its eligible individuals (ITA s. 122.6 "eligible individual" (b)(ii)). Reported on the run.
     */
    @Documented
    @Constraint(validatedBy = SharedWithinEligible.Validator.class)
    @Target(TYPE)
    @Retention(RUNTIME)
    public @interface SharedWithinEligible {

        String message() default "must be within the eligible months";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};

        final class Validator implements ConstraintValidator<SharedWithinEligible, Custody> {

            @SuppressWarnings("ConstantValue")
            @Override
            public boolean isValid(Custody custody, ConstraintValidatorContext context) {
                if (custody == null || custody.getEligible() == null || custody.getSharedCustody() == null) {
                    return true;
                }
                var eligible = custody.getEligible().stream()
                        .filter(run -> run != null && run.getFrom() != null)
                        .toList();
                if (eligible.isEmpty()) {
                    return true;
                }
                var violations = new Violations(context);
                var shared = custody.getSharedCustody();
                for (int i = 0; i < shared.size(); i++) {
                    var run = shared.get(i);
                    if (run != null && run.getFrom() != null && !covered(run, eligible)) {
                        violations.at(violations.defaultMessage(), "sharedCustody", i);
                    }
                }
                return violations.none();
            }

            /** Whether every month of {@code run} is in one of {@code eligible}'s, walked run by run. */
            private static boolean covered(MonthPeriod run, List<MonthPeriod> eligible) {
                YearMonth month = run.getFrom();
                while (true) {
                    var from = month;
                    var holding = eligible.stream().filter(e -> e.covers(from)).findFirst();
                    if (holding.isEmpty()) {
                        return false;
                    }
                    var end = holding.get().findTo();
                    if (end.isEmpty()
                            || run.findTo().filter(to -> !to.isAfter(end.get())).isPresent()) {
                        return true;
                    }
                    month = end.get().plusMonths(1);
                }
            }
        }
    }
}
