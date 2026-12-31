package com.jagsits.financial.personal.tosi;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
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

/**
 * Each death in its place: a spouse's or another spouse's in the year (one who died before it was no spouse in it, and
 * is the deceased spouse); the deceased spouse's given, before the year ((1.1)(c)(ii): their last taxation year, a
 * spouse dying in the year being the spouse's or another spouse's); that of a person shares came from given, in or
 * before the year ((1.1)(b): property acquired as a consequence of their death).
 */
@Documented
@Constraint(validatedBy = DeathDates.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DeathDates {

    String message() default "must be in the year: a spouse who died before it is the deceasedSpouse";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DeathDates, TosiRequest> {

        static final String DECEASED_SPOUSE_GIVEN =
                "must be given: s. 120.4(1.1)(c)(ii) reads the deceased spouse's last taxation year";
        static final String DECEASED_SPOUSE_BEFORE =
                "must be before the year: a spouse dying in the year is the spouse's or another spouse's deathDate";
        static final String INHERITED_FROM_GIVEN =
                "must be given: s. 120.4(1.1)(b) reaches property acquired as a consequence of a death";
        static final String INHERITED_FROM_BY = "must be in or before the year";

        @Override
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1.1)(b)", name = "Property acquired on a death")
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1.1)(c)", name = "Spouse's excluded amounts")
        @SuppressWarnings("ConstantValue")
        public boolean isValid(TosiRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getYear() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            Year year = request.getYear();
            String inTheYear = context.getDefaultConstraintMessageTemplate();
            request.findSpouse()
                    .flatMap(TosiRequest.Individual::findDeathDate)
                    .filter(death -> !Year.from(death).equals(year))
                    .ifPresent(_ -> violations.at(inTheYear, "spouse", "deathDate"));
            var others = request.getOtherSpouses();
            for (int k = 0; others != null && k < others.size(); k++) {
                var other = others.get(k);
                LocalDate death = other == null ? null : other.findDeathDate().orElse(null);
                if (death != null && !Year.from(death).equals(year)) {
                    violations.at(inTheYear, "otherSpouses", k, "deathDate");
                }
            }
            request.findDeceasedSpouse().ifPresent(deceased -> {
                var death = deceased.findDeathDate();
                if (death.isEmpty()) {
                    violations.at(DECEASED_SPOUSE_GIVEN, "deceasedSpouse", "deathDate");
                } else if (!Year.from(death.get()).isBefore(year)) {
                    violations.at(DECEASED_SPOUSE_BEFORE, "deceasedSpouse", "deathDate");
                }
            });
            var dividends = request.getDividends();
            for (int k = 0; dividends != null && k < dividends.size(); k++) {
                var from = dividends.get(k) == null
                        ? null
                        : dividends.get(k).findInheritedFrom().orElse(null);
                if (from == null) {
                    continue;
                }
                var death = from.findDeathDate();
                if (death.isEmpty()) {
                    violations.at(INHERITED_FROM_GIVEN, "dividends", k, "inheritedFrom", "deathDate");
                } else if (Year.from(death.get()).isAfter(year)) {
                    violations.at(INHERITED_FROM_BY, "dividends", k, "inheritedFrom", "deathDate");
                }
            }
            return violations.none();
        }
    }
}
