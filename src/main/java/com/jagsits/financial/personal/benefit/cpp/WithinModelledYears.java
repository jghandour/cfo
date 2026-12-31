package com.jagsits.financial.personal.benefit.cpp;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.time.temporal.Temporal;
import java.util.List;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;
import org.jspecify.annotations.Nullable;

/**
 * Nothing the request asks reaches the CPP as it stood before 1975, which isn't modelled
 * ({@link CppRules#modelledFrom}): no benefit first paid (a survivor's own disability pension too), pension's parts
 * indexed from, disability deemed or death before it, and for an estimate at each age no start at the earliest age
 * before it. Reported on each field.
 */
@Documented
@Constraint(validatedBy = WithinModelledYears.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface WithinModelledYears {

    String message() default "must not be before {from}: the CPP's earlier rules aren't modelled";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<WithinModelledYears, CppEstimateRequest> {

        private final CppRules rules;

        @SuppressWarnings("ConstantValue")
        @Override
        public boolean isValid(CppEstimateRequest request, ConstraintValidatorContext context) {
            if (request == null) {
                return true;
            }
            Year from = rules.modelledFrom();
            var check = new Check(from, context);
            switch (request.getSource()) {
                case null -> {}
                case CppEarningsRecord record -> disabilities(record, check);
                case CppServiceCanadaEstimate _ -> {}
            }
            switch (request.getStarts()) {
                case null -> {}
                case CppCalculator.EachAge _ -> eachAge(request.getBirthDate(), from, check);
                case CppCalculator.OneStart one -> oneStart(one, check);
            }
            return check.valid;
        }

        private static void disabilities(CppEarningsRecord record, Check check) {
            if (record.getDisabilities() == null) {
                return;
            }
            for (int i = 0; i < record.getDisabilities().size(); i++) {
                var disability = record.getDisabilities().get(i);
                if (disability != null) {
                    check.month(disability.getFrom(), List.of("source", "disabilities"), i, "from");
                }
            }
        }

        private void eachAge(@Nullable LocalDate birthDate, Year from, Check check) {
            if (birthDate == null) {
                return;
            }
            // An estimate at each age starts one at the earliest age (s. 67(3.1)(a)).
            LocalDate earliestBirth = from.atMonth(1).minusMonths(1).atDay(1).minusYears(rules.earliestAge());
            if (birthDate.isBefore(earliestBirth)) {
                check.report(earliestBirth, List.of("birthDate"));
            }
        }

        private static void oneStart(CppCalculator.OneStart one, Check check) {
            check.month(one.getFirstPayment(), List.of("starts", "firstPayment"));
            var death = one.findDeath().orElse(null);
            if (death == null) {
                return;
            }
            check.month(
                    death.getDate() == null ? null : YearMonth.from(death.getDate()),
                    List.of("starts", "death", "date"));
            var survivor = death.findSurvivor().orElse(null);
            if (survivor == null) {
                return;
            }
            if (survivor.getDisabilityPensions() != null) {
                for (int i = 0; i < survivor.getDisabilityPensions().size(); i++) {
                    var pension = survivor.getDisabilityPensions().get(i);
                    if (pension != null) {
                        check.month(
                                pension.getFirstPayment(),
                                List.of("starts", "death", "survivor", "disabilityPensions"),
                                i,
                                "firstPayment");
                    }
                }
            }
            if (survivor.getPostRetirementDisabilityBenefits() != null) {
                for (int i = 0;
                        i < survivor.getPostRetirementDisabilityBenefits().size();
                        i++) {
                    var benefit = survivor.getPostRetirementDisabilityBenefits().get(i);
                    if (benefit != null) {
                        check.month(
                                benefit.getFirstPayment(),
                                List.of("starts", "death", "survivor", "postRetirementDisabilityBenefits"),
                                i,
                                "firstPayment");
                    }
                }
            }
            var own = survivor.findRetirementPension().orElse(null);
            if (own != null) {
                List<String> at = List.of("starts", "death", "survivor", "retirementPension");
                check.month(own.getFirstPayment(), concat(at, "firstPayment"));
                check.year(own.getIndexedFrom(), concat(at, "indexedFrom"));
                var reworked = own.getReworked();
                for (int i = 0; reworked != null && i < reworked.size(); i++) {
                    if (reworked.get(i) != null) {
                        check.month(reworked.get(i).getFrom(), concat(at, "reworked"), i, "from");
                    }
                }
            }
        }

        private static List<String> concat(List<String> path, String node) {
            return Stream.concat(path.stream(), Stream.of(node)).toList();
        }
    }

    final class Check {
        private final Year from;
        private final ConstraintValidatorContext context;
        boolean valid = true;

        Check(Year from, ConstraintValidatorContext context) {
            this.from = from;
            this.context = context;
            context.disableDefaultConstraintViolation();
        }

        void month(@Nullable YearMonth month, List<String> path) {
            if (month != null && Year.from(month).isBefore(from)) {
                report(from.atMonth(1), path);
            }
        }

        void month(@Nullable YearMonth month, List<String> list, int index, String field) {
            if (month == null || !Year.from(month).isBefore(from)) {
                return;
            }
            valid = false;
            var node = start(from.atMonth(1), list.getFirst());
            for (String name : list.subList(1, list.size())) {
                node = node.addPropertyNode(name);
            }
            node.addPropertyNode(field).inIterable().atIndex(index).addConstraintViolation();
        }

        void year(@Nullable Year year, List<String> path) {
            if (year != null && year.isBefore(from)) {
                report(from, path);
            }
        }

        void report(Temporal earliest, List<String> path) {
            valid = false;
            var node = start(earliest, path.getFirst());
            for (String name : path.subList(1, path.size())) {
                node = node.addPropertyNode(name);
            }
            node.addConstraintViolation();
        }

        private ConstraintValidatorContext.ConstraintViolationBuilder.NodeBuilderCustomizableContext start(
                Temporal earliest, String first) {
            return context.unwrap(HibernateConstraintValidatorContext.class)
                    .addMessageParameter("from", earliest)
                    .buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode(first);
        }
    }
}
