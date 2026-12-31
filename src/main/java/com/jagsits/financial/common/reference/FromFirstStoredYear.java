package com.jagsits.financial.common.reference;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;
import org.jspecify.annotations.Nullable;

/**
 * Every year a request makes its calculator read ({@link YearsRead}) has a table of its own: a year before the
 * calculator's first stored table is refused, as the law fixes that year's figures and none are stored. The first year
 * is the calculator's own, read from the tables it reports having read ({@link Calculator#tablesUsed}), not written
 * here. Reported on the field that gives the year.
 */
@Documented
@Constraint(validatedBy = FromFirstStoredYear.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface FromFirstStoredYear {

    String message() default "must be {from} or later: no earlier year's figures are stored";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /** The calculators whose tables the years are read from: a year must be in the tables of each. */
    Class<? extends Calculator>[] value();

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<FromFirstStoredYear, YearsRead> {

        private final Calculators calculators;
        private Class<? extends Calculator>[] types = newTypes();

        /**
         * The latest first stored year of the calculators' tables past each year read: of the stored tables alone, so
         * worked once a year (a request reads the same year at each of its pays).
         */
        private final Map<Year, Optional<Year>> firstStored = new ConcurrentHashMap<>();

        @Override
        public void initialize(FromFirstStoredYear annotation) {
            types = annotation.value();
        }

        @SuppressWarnings("unchecked")
        private static Class<? extends Calculator>[] newTypes() {
            return (Class<? extends Calculator>[]) new Class<?>[0];
        }

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(YearsRead request, ConstraintValidatorContext validation) {
            if (request == null) {
                return true;
            }
            return refuseBefore(request.yearsRead(), validation);
        }

        /** Reports each year before the latest first stored table of the calculators; whether there was none. */
        private boolean refuseBefore(List<YearsRead.YearRead> reads, ConstraintValidatorContext validation) {
            boolean valid = true;
            for (var read : reads) {
                Year first = firstStored
                        .computeIfAbsent(read.year(), this::latestFirstStored)
                        .orElse(null);
                if (first == null) {
                    continue;
                }
                if (valid) {
                    validation.disableDefaultConstraintViolation();
                    valid = false;
                }
                report(read.shown().apply(first), read.path(), validation);
            }
            return valid;
        }

        private Optional<Year> latestFirstStored(Year year) {
            return Arrays.stream(types)
                    .map(calculators::of)
                    .map(calculator -> firstStored(calculator, year))
                    .filter(Objects::nonNull)
                    .max(Comparator.naturalOrder());
        }

        /** The first year of a table the year would be estimated from, if it is before it. */
        private static @Nullable Year firstStored(Calculator calculator, Year year) {
            return calculator.tablesUsed(year).read().stream()
                    .filter(table -> {
                        Year published = table.year();
                        Year estimatedFrom = table.estimatedFrom();
                        return published != null && estimatedFrom != null && estimatedFrom.isBefore(published);
                    })
                    .map(PublishedTable::year)
                    .filter(Objects::nonNull)
                    .max(Comparator.naturalOrder())
                    .orElse(null);
        }

        private static void report(Object first, List<Object> path, ConstraintValidatorContext validation) {
            var builder = validation
                    .unwrap(HibernateConstraintValidatorContext.class)
                    .addMessageParameter("from", first)
                    .buildConstraintViolationWithTemplate(validation.getDefaultConstraintMessageTemplate());
            // A name adds a node; an index after it puts that node in its list.
            var named = builder.addPropertyNode((String) path.getFirst());
            ConstraintValidatorContext.ConstraintViolationBuilder.NodeBuilderDefinedContext indexed = null;
            for (Object step : path.subList(1, path.size())) {
                if (step instanceof Integer index) {
                    indexed = named.inIterable().atIndex(index);
                } else if (indexed != null) {
                    named = indexed.addPropertyNode((String) step);
                    indexed = null;
                } else {
                    named = named.addPropertyNode((String) step);
                }
            }
            if (indexed != null) {
                indexed.addConstraintViolation();
            } else {
                named.addConstraintViolation();
            }
        }
    }
}
