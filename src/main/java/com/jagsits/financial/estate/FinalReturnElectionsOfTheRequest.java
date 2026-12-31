package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.estate.SharesAtDeathCalculator.FinalReturnElections;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import com.jagsits.financial.personal.tax.PersonalTaxElections;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Each finalReturnElections entry names one filing (a deceased and a way, a deceased alone: their return with their
 * shares passing to the spouse, the joint filing of two deaths, or neither: the household's without the shares), no
 * other entry the same; its deceased one of finalReturns' people dying in the
 * year; its elections' people finalReturns' own, in order and as many, and its dependants as many; and an election
 * finalReturns gives not given again different. Personal tax's own rules on the elections are its calculator's, on
 * each filing as worked.
 */
@Documented
@Constraint(validatedBy = FinalReturnElectionsOfTheRequest.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface FinalReturnElectionsOfTheRequest {

    String message() default "must name one filing";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<FinalReturnElectionsOfTheRequest, SharesAtDeathRequest> {

        static final String OWN = "must be the person's own where it gives it";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getFinalReturnElections() == null
                    || request.getFinalReturns() == null
                    || request.getFinalReturns().getPeople() == null
                    || request.getFinalReturns().getDependants() == null) {
                return true;
            }
            var errors = new ArrayList<ValidationError>();
            var filings = new HashSet<List<@Nullable Object>>();
            var entries = request.getFinalReturnElections();
            for (int f = 0; f < entries.size(); f++) {
                var entry = entries.get(f);
                if (entry != null) {
                    errors.addAll(refused(request, entry, "finalReturnElections[" + f + "]", filings));
                }
            }
            if (errors.isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            errors.forEach(violations::at);
            return false;
        }

        @SuppressWarnings("ConstantValue")
        private static List<ValidationError> refused(
                SharesAtDeathRequest request,
                FinalReturnElections entry,
                String at,
                Set<List<@Nullable Object>> filings) {
            var errors = new ArrayList<ValidationError>();
            var deceased = entry.findDeceasedId();
            var way = entry.findWay();
            boolean named = deceased.isPresent() && !entry.jointlyGiven();
            boolean joint = entry.isJointly() && deceased.isEmpty() && way.isEmpty();
            boolean without = !entry.jointlyGiven() && deceased.isEmpty() && way.isEmpty();
            if (!named && !joint && !without) {
                errors.add(ValidationError.of(
                        at,
                        "must name one filing: deceasedId and way, deceasedId alone (their return with their shares"
                                + " passing to the spouse, where none passes to the estate), jointly true alone, or"
                                + " none of them (the returns without the shares)"));
            } else if (named && !diesInTheYear(request, deceased.get())) {
                errors.add(ValidationError.of(
                        at + ".deceasedId", "must be one of finalReturns' people dying in the year"));
            } else if (named && way.isEmpty() && passesToTheEstate(request, deceased.get())) {
                // Their return with their shares passing to the spouse alone is reported only where none passes to
                // the estate (as read in R1: a holding whose passing to the spouse is refused is the estate's).
                errors.add(ValidationError.of(at, FinalReturnsFiler.UNREPORTED));
            } else if (joint && holders(request) < 2) {
                errors.add(
                        ValidationError.of(at + ".jointly", "must be left out with fewer than two deaths in the year"));
            } else {
                var filing = new ArrayList<@Nullable Object>();
                filing.add(deceased.orElse(null));
                filing.add(way.orElse(null));
                filing.add(joint);
                if (!filings.add(filing)) {
                    errors.add(ValidationError.of(at, "must name a filing no other entry names"));
                }
            }
            var elections = entry.getElections();
            if (elections == null || elections.getPeople() == null || elections.getDependants() == null) {
                return errors;
            }
            var household = request.getFinalReturns();
            var ids = elections.getPeople().stream()
                    .map(p -> p == null ? null : p.getId())
                    .toList();
            var own = household.getPeople().stream()
                    .map(p -> p == null ? null : p.getId())
                    .toList();
            boolean lined = true;
            if (!ids.equals(own)) {
                lined = false;
                errors.add(ValidationError.of(
                        at + ".elections.people", "must be finalReturns' people, in its order and as many"));
            }
            if (elections.getDependants().size() != household.getDependants().size()) {
                lined = false;
                errors.add(ValidationError.of(at + ".elections.dependants", "must be as many as finalReturns'"));
            }
            if (lined
                    && household.getPeople().stream().allMatch(Objects::nonNull)
                    && household.getDependants().stream().allMatch(Objects::nonNull)) {
                errors.addAll(conflicts(elections, PersonalTaxElections.of(household), at + ".elections."));
            }
            return errors;
        }

        /** Each election finalReturns gives that the entry gives differently, on the entry's field. */
        private static List<ValidationError> conflicts(
                PersonalTaxElections entry, PersonalTaxElections own, String at) {
            var errors = new ArrayList<ValidationError>();
            for (int i = 0; i < entry.getPeople().size(); i++) {
                var given = entry.getPeople().get(i);
                var theirs = own.getPeople().get(i);
                if (given == null) {
                    continue;
                }
                for (var field : PersonalTaxElections.PERSON_FIELDS) {
                    var a = given.election(field);
                    var b = theirs.election(field);
                    if (a != null && b != null && !a.equals(b)) {
                        errors.add(ValidationError.of(at + "people[" + i + "]." + field, OWN));
                    }
                }
            }
            for (int i = 0; i < entry.getDependants().size(); i++) {
                var given = entry.getDependants().get(i);
                var a = given == null ? Optional.empty() : given.findClaims();
                var b = own.getDependants().get(i).findClaims();
                if (a.isPresent() && b.isPresent() && !a.equals(b)) {
                    errors.add(ValidationError.of(at + "dependants[" + i + "].claims", OWN));
                }
            }
            return errors;
        }

        @SuppressWarnings("ConstantValue")
        private static boolean diesInTheYear(SharesAtDeathRequest request, PersonId deceased) {
            var year = request.findYear();
            return request.getFinalReturns().getPeople().stream()
                    .filter(p -> p != null && deceased.equals(p.getId()))
                    .map(PersonalTaxRequest.Taxpayer::findDateOfDeath)
                    .anyMatch(death -> death.isPresent()
                            && year.map(y -> y.equals(Year.from(death.get()))).orElse(true));
        }

        /** Whether a holding of {@code deceased} passes to the estate, or is read as the estate's (R1). */
        @SuppressWarnings("ConstantValue")
        private static boolean passesToTheEstate(SharesAtDeathRequest request, PersonId deceased) {
            return request.getHoldings() != null
                    && request.getHoldings().stream()
                            .anyMatch(h -> h != null
                                    && deceased.equals(h.getHolderId())
                                    && h.getCorporationId() != null
                                    && request.passesToTheEstate(h));
        }

        /**
         * How many of the holdings' holders the estate takes shares of: the deaths whose ways the joint filing files
         * together.
         */
        @SuppressWarnings("ConstantValue")
        private static long holders(SharesAtDeathRequest request) {
            if (request.getHoldings() == null) {
                return 0;
            }
            return request.getHoldings().stream()
                    .filter(h -> h != null && h.getHolderId() != null && request.passesToTheEstate(h))
                    .map(SharesAtDeathCalculator.Holding::getHolderId)
                    .distinct()
                    .count();
        }
    }
}
