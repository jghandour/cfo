package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A subsidiary's winding-up distribution is in the years Income Tax Regulations s. 5301(6) reads it in: one this year
 * in the parent's taxation year and the subsidiary's ((a): "the taxation year of the parent that includes the
 * particular time", the subsidiary's "taxation year that includes the particular time"), one an opening gives in the
 * parent's last ((c): "the taxation year of the parent that includes the particular time", the one before this). An
 * opening's subsidiary first gave the parent an asset before this year (s. 88(1)(e.9)(i): a year "that begins after the
 * parent received an asset of the subsidiary"), and not after its property was distributed. A winding-up commences
 * by its distribution (an opening's before the parent's year, its losses the parent's for that year, "any taxation
 * year commencing after the commencement of the winding-up", s. 88(1.1), (1.2)), and s. 88(1.1)(f) and (1.2)(d)'s election is given only where it commenced before the
 * parent's year (a loss of the parent's for a year "beginning after the commencement of the winding-up").
 */
@Documented
@Constraint(validatedBy = DistributionsInTheirYears.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DistributionsInTheirYears {

    String message() default Validator.MESSAGE;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DistributionsInTheirYears, CorporateTaxRequest> {

        static final String MESSAGE = "must be in the corporation's tax year";
        private static final String SUBSIDIARY_YEAR = "must be in the subsidiary's tax year";
        private static final String LAST_YEAR = "must be in the corporation's last tax year";
        private static final String BEFORE_THE_YEAR = "must be before the corporation's tax year";
        private static final String AFTER_FIRST_RECEIPT = "must be on or after its firstAssetReceivedDate";
        private static final String AFTER_THE_DISTRIBUTION = "must be on or before its distributionDate";
        private static final String NO_PRECEDING_YEAR_ELECTION =
                "must be left out: the winding-up commenced in the corporation's tax year, so no loss is its for a year"
                        + " beginning after it (s. 88(1.1)(f), (1.2)(d))";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CorporateTaxRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getCorporations() == null
                    || request.findYear().isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            check(request, context.getDefaultConstraintMessageTemplate(), violations);
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        static void check(CorporateTaxRequest request, String defaultMessage, Violations violations) {
            var year = request.findYear();
            var corporations = request.getCorporations();
            if (corporations == null || year.isEmpty()) {
                return;
            }
            Map<CorporationId, CorporateTaxYear> byId = new HashMap<>();
            corporations.forEach(c -> {
                if (c != null && c.getId() != null) {
                    byId.putIfAbsent(c.getId(), c);
                }
            });
            for (int i = 0; i < corporations.size(); i++) {
                var c = corporations.get(i);
                if (c == null) {
                    continue;
                }
                distributionsThisYear(violations, defaultMessage, year.get(), c, i, byId);
                distributionsLastYear(violations, year.get(), c, i);
            }
        }

        private static void distributionsThisYear(
                Violations violations,
                String defaultMessage,
                Year year,
                CorporateTaxYear c,
                int index,
                Map<CorporationId, CorporateTaxYear> byId) {
            var distributions = c.getSubsidiaryDistributions();
            for (int j = 0; j < distributions.size(); j++) {
                var distribution = distributions.get(j);
                var day = distribution == null ? null : distribution.getDistributionDate();
                if (day == null) {
                    continue;
                }
                String message = null;
                if (!c.taxYear(year).contains(day)) {
                    message = defaultMessage;
                } else if (distribution.findTransferred().isEmpty()) {
                    var subsidiary =
                            distribution.getCorporationId() == null ? null : byId.get(distribution.getCorporationId());
                    if (subsidiary != null && !subsidiary.taxYear(year).contains(day)) {
                        message = SUBSIDIARY_YEAR;
                    }
                }
                if (message != null) {
                    violations.at(message, "corporations", index, "subsidiaryDistributions", j, "distributionDate");
                }
                var commenced = distribution.findWindingUpCommenced();
                if (commenced.isPresent() && commenced.get().isAfter(day)) {
                    violations.at(
                            AFTER_THE_DISTRIBUTION,
                            "corporations",
                            index,
                            "subsidiaryDistributions",
                            j,
                            "windingUpCommenced");
                }
            }
            lossesToPrecedingYearRefused(c, index, year).forEach(violations::at);
        }

        /**
         * The corporation's s. 88(1.1)(f) and (1.2)(d) elections given where they can't arise, each on its path from the
         * corporations' list, the corporation at {@code index}.
         */
        @SuppressWarnings("ConstantValue")
        static List<ValidationError> lossesToPrecedingYearRefused(CorporateTaxYear c, int index, Year year) {
            var errors = new ArrayList<ValidationError>();
            var distributions = c.getSubsidiaryDistributions();
            for (int j = 0; j < distributions.size(); j++) {
                var distribution = distributions.get(j);
                if (distribution != null
                        && distribution.getDistributionDate() != null
                        && distribution.findLossesToPrecedingYear().isPresent()
                        && !distribution.lossesToPrecedingYearArise(c.taxYear(year))) {
                    errors.add(ValidationError.of(
                            "corporations[" + index + "].subsidiaryDistributions[" + j + "].lossesToPrecedingYear",
                            NO_PRECEDING_YEAR_ELECTION));
                }
            }
            return errors;
        }

        /** The parent's last year as the engine takes it ({@link Opening#lastYear}). */
        private static void distributionsLastYear(Violations violations, Year year, CorporateTaxYear c, int index) {
            var opening = c.getOpening();
            if (opening == null || opening.getWoundUpSubsidiaries() == null) {
                return;
            }
            var start = c.taxYear(year).start();
            var lastYear = opening.lastYear(start);
            var subsidiaries = opening.getWoundUpSubsidiaries();
            for (int j = 0; j < subsidiaries.size(); j++) {
                var subsidiary = subsidiaries.get(j);
                if (subsidiary == null) {
                    continue;
                }
                var day = subsidiary.findDistributionDate().orElse(null);
                var received = subsidiary.findFirstAssetReceivedDate().orElse(null);
                if (received != null && !received.isBefore(start)) {
                    violations.at(
                            BEFORE_THE_YEAR,
                            "corporations",
                            index,
                            "opening",
                            "woundUpSubsidiaries",
                            j,
                            "firstAssetReceivedDate");
                }
                String message = null;
                if (day != null && !lastYear.contains(day)) {
                    message = LAST_YEAR;
                } else if (day != null && received != null && day.isBefore(received)) {
                    message = AFTER_FIRST_RECEIPT;
                }
                if (message != null) {
                    violations.at(
                            message, "corporations", index, "opening", "woundUpSubsidiaries", j, "distributionDate");
                }
                var commenced = subsidiary.findWindingUpCommenced().orElse(null);
                String commencedMessage = null;
                if (commenced != null && !commenced.isBefore(start)) {
                    commencedMessage = BEFORE_THE_YEAR;
                } else if (commenced != null && day != null && commenced.isAfter(day)) {
                    commencedMessage = AFTER_THE_DISTRIBUTION;
                }
                if (commencedMessage != null) {
                    violations.at(
                            commencedMessage,
                            "corporations",
                            index,
                            "opening",
                            "woundUpSubsidiaries",
                            j,
                            "windingUpCommenced");
                }
            }
        }
    }
}
