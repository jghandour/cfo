package com.jagsits.financial.personal.tosi;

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
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Each dividend's day is in the year, and given where the excluded shares' taxation year turns on it (one of its
 * corporation's taxation years ends in the year before December 31) or whether a spouse is one when it's received
 * ((1.1)(c)(i): a spouse's union begins or ends in the year).
 */
@Documented
@Constraint(validatedBy = DividendDays.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface DividendDays {

    String message() default "must be given: a taxation year of the corporation ends in the year before December 31";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DividendDays, TosiRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(TosiRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getYear() == null
                    || request.getCorporations() == null
                    || request.getDividends() == null) {
                return true;
            }
            Year year = request.getYear();
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var dividends = request.getDividends();
            for (int k = 0; k < dividends.size(); k++) {
                var dividend = dividends.get(k);
                if (dividend == null) {
                    continue;
                }
                var day = dividend.findReceivedOn();
                String message = null;
                if (day.isPresent() && !Year.from(day.get()).equals(year)) {
                    message = "must be in the year";
                } else if (day.isEmpty() && endsInTheYear(request, dividend, year)) {
                    message = context.getDefaultConstraintMessageTemplate();
                } else if (day.isEmpty() && aUnionChanges(request)) {
                    message = "must be given: a spouse's union begins or ends in the year";
                }
                if (message != null) {
                    violations.at(message, "dividends", k, "receivedOn");
                }
            }
            return violations.none();
        }

        private static boolean aUnionChanges(TosiRequest request) {
            var spouses = new ArrayList<TosiRequest.@Nullable Individual>();
            request.findSpouse().ifPresent(spouses::add);
            if (request.getOtherSpouses() != null) {
                spouses.addAll(request.getOtherSpouses());
            }
            return spouses.stream()
                    .filter(Objects::nonNull)
                    .anyMatch(s -> s.findUnionStartDate().isPresent()
                            || s.findUnionEndDate().isPresent());
        }

        private static boolean endsInTheYear(TosiRequest request, TosiRequest.Dividend dividend, Year year) {
            LocalDate last = year.atDay(year.length());
            return request.getCorporations().stream()
                    .filter(Objects::nonNull)
                    .filter(c -> Objects.equals(c.getId(), dividend.getCorporationId()))
                    .filter(c -> c.getTaxationYears() != null)
                    .flatMap(c -> c.getTaxationYears().stream())
                    .filter(Objects::nonNull)
                    .map(TosiRequest.TaxationYear::getEnd)
                    .filter(Objects::nonNull)
                    .anyMatch(end -> Year.from(end).equals(year) && end.isBefore(last));
        }
    }
}
