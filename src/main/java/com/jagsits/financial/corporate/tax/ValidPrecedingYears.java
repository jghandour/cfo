package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.CarryBackWindow;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.ValidationError;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Each entry of {@code precedingYears} is a calendar year from three before the request's to its own, with no preceding
 * years of its own; each corporation it holds that the request holds too is filed for one of its three taxation years
 * before this one (s. 111(1)(a), (b), s. 186(1)(d): "the 3 taxation years immediately preceding"; lines 901 to 903, 911
 * to 913 and 951 to 953), counted by its own years ({@link CorporateTaxYear#precedingTaxationYearEnds}), and no other
 * entry holds its same year, so two entries may share a calendar year where a short year puts two of a corporation's in
 * it; each corporation's years are given latest first, no entry holding a year of it later than one an entry before it
 * holds, so the entries are reworked in the order of its years ({@link PrecedingFilings.Entry}); and no corporation
 * gives {@code futureTaxConsequences} beside {@code precedingYears} (Schedule 53 Part 2 is worked from them).
 */
@Documented
@Constraint(validatedBy = ValidPrecedingYears.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface ValidPrecedingYears {

    String message() default "must be valid preceding years";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidPrecedingYears, CorporateTaxRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CorporateTaxRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            var errors = refused(request, "the request's year");
            if (errors.isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            errors.forEach(violations::at);
            return false;
        }

        /**
         * What the rule refuses of the request, its year named as {@code yearNamed} in the message: the corporations
         * filed for its year with its preceding years.
         */
        @SuppressWarnings("ConstantValue")
        static List<ValidationError> refused(CorporateTaxRequest request, String yearNamed) {
            var errors = new ArrayList<ValidationError>();
            if (request.getPrecedingYears() == null
                    || request.getPrecedingYears().isEmpty()) {
                return errors;
            }
            var yearOpt = request.findYear();
            var held = new HashSet<String>();
            // The earliest year of each corporation the entries before hold, by its last day.
            var earliest = new HashMap<String, LocalDate>();
            var preceding = request.getPrecedingYears();
            for (int p = 0; p < preceding.size(); p++) {
                var entry = preceding.get(p);
                if (entry == null) {
                    continue;
                }
                String at = "precedingYears[" + p + "]";
                var entryYear = entry.findYear();
                if (entryYear.isEmpty()) {
                    errors.add(ValidationError.of(at + ".year", "must be given"));
                } else if (yearOpt.isPresent()) {
                    Year year = yearOpt.get();
                    Year py = entryYear.get();
                    if (py.isAfter(year) || py.isBefore(year.minusYears(CarryBackWindow.YEARS))) {
                        errors.add(ValidationError.of(
                                at + ".year", "must be one of the three years before " + yearNamed + " or its own"));
                    } else {
                        precedingYearsOf(request, entry, py, at, held, errors);
                        if (entry.getCorporations() != null) {
                            var later = new ArrayList<String>();
                            for (var c : entry.getCorporations()) {
                                if (c == null || c.getId() == null) {
                                    continue;
                                }
                                String id = c.getId().value();
                                LocalDate end = c.taxYear(py).end();
                                LocalDate before = earliest.get(id);
                                if (before != null && end.isAfter(before)) {
                                    later.add(id);
                                } else {
                                    earliest.put(id, end);
                                }
                            }
                            if (!later.isEmpty()) {
                                errors.add(ValidationError.of(
                                        at + ".year",
                                        "must not hold a taxation year of " + String.join(", ", later)
                                                + " later than one an entry before it holds (each corporation's years"
                                                + " are given latest first)"));
                            }
                        }
                    }
                }
                if (entry.getPrecedingYears() != null
                        && !entry.getPrecedingYears().isEmpty()) {
                    errors.add(ValidationError.of(
                            at + ".precedingYears",
                            "must be empty: a preceding year carries no preceding years of its own"));
                }
            }
            if (request.getCorporations() != null) {
                var corporations = request.getCorporations();
                for (int i = 0; i < corporations.size(); i++) {
                    var c = corporations.get(i);
                    if (c != null
                            && c.getFutureTaxConsequences() != null
                            && !c.getFutureTaxConsequences().isEmpty()) {
                        errors.add(ValidationError.of(
                                "corporations[" + i + "].futureTaxConsequences",
                                "must be left out when precedingYears are given: the calculator works Schedule 53 Part"
                                        + " 2 from them"));
                    }
                }
            }
            return errors;
        }

        /**
         * Refuses at {@code precedingYears[p].corporations[j].taxYearEnd} each corporation of {@code entry} the request
         * holds whose year isn't one of its three before this one, or one another entry already holds ({@code held}).
         */
        @SuppressWarnings("ConstantValue")
        private static void precedingYearsOf(
                CorporateTaxRequest request,
                CorporateTaxRequest entry,
                Year entryYear,
                String at,
                Set<String> held,
                List<ValidationError> errors) {
            if (entry.getCorporations() == null || request.getCorporations() == null) {
                return;
            }
            Year year = request.getYear();
            var corporations = entry.getCorporations();
            for (int j = 0; j < corporations.size(); j++) {
                var c = corporations.get(j);
                if (c == null || c.getId() == null) {
                    continue;
                }
                var inRequest = request.getCorporations().stream()
                        .filter(r -> r != null && c.getId().equals(r.getId()))
                        .findFirst();
                if (inRequest.isEmpty()) {
                    continue;
                }
                LocalDate end = c.taxYear(entryYear).end();
                boolean preceding = inRequest.get().isPrecededBy(year, c, entryYear);
                String field = at + ".corporations[" + j + "].taxYearEnd";
                if (!preceding) {
                    errors.add(ValidationError.of(
                            field,
                            "must be one of the corporation's three taxation years before this one ("
                                    + provisions(inRequest.get().getClaims().getCarryBack())
                                    + ")"));
                } else if (!held.add(c.getId() + "@" + end)) {
                    errors.add(ValidationError.of(field, "must not repeat the corporation's year another entry holds"));
                }
            }
        }

        /** The provisions whose lines the corporation's carry-back would take: s. 111(1)(a), and (b) or 186(1)(d). */
        private static String provisions(CarryBack asked) {
            var named = new ArrayList<String>(List.of("ITA s. 111(1)(a)"));
            if (asked.isCapitalGiven()) {
                named.add("s. 111(1)(b)");
            }
            if (asked.nonCapitalLossesForPartIV().stream().anyMatch(Money::isPositive)) {
                named.add("s. 186(1)(d)");
            }
            return String.join(", ", named);
        }
    }
}
