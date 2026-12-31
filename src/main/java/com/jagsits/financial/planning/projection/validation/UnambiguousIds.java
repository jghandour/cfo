package com.jagsits.financial.planning.projection.validation;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;
import static java.util.stream.Collectors.toSet;

import com.jagsits.financial.common.id.Id;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * A corporation's id is no person's or account's, and a trust's no person's or corporation's: a reference that may name
 * either (an owner, a shareholder, a funding source) would otherwise be read as the one resolved first; and an outside
 * person's no corporation's, trust's or estate's (`<id>-estate`): the association reads them all as one kind of
 * party, and its own request would refuse the clash in place of the plan's validation.
 */
@Documented
@Constraint(validatedBy = UnambiguousIds.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
public @interface UnambiguousIds {

    String message() default "is also a person's or an account's id";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<UnambiguousIds, ProjectionRequest> {

        @Override
        public boolean isValid(ProjectionRequest request, ConstraintValidatorContext context) {
            var ids = PlanIds.of(context);
            Set<String> people = values(ids.people());
            Set<String> accounts = values(Stream.concat(
                            ids.accounts().stream(),
                            request.getCorporations().stream()
                                    .flatMap(c -> c.getAccounts().stream())
                                    .filter(Objects::nonNull)
                                    .map(Account::getId)
                                    .filter(Objects::nonNull))
                    .collect(toSet()));
            Set<String> corporations = values(ids.corporations());
            Set<String> trusts = values(ids.trusts());
            Set<String> estates = values(ids.estates());
            var violations = new Violations(context);
            var corporationList = request.getCorporations();
            for (int i = 0; i < corporationList.size(); i++) {
                var id = corporationList.get(i).getId();
                if (id == null) {
                    continue;
                }
                if (people.contains(id.value())) {
                    violations.at("is also a person's id", "corporations", i, "id");
                }
                if (accounts.contains(id.value())) {
                    violations.at("is also an account's id", "corporations", i, "id");
                }
            }
            var trustList = request.getTrusts();
            for (int i = 0; i < trustList.size(); i++) {
                var id = trustList.get(i).getId();
                if (id == null) {
                    continue;
                }
                if (people.contains(id.value())) {
                    violations.at("is also a person's id", "trusts", i, "id");
                }
                if (corporations.contains(id.value())) {
                    violations.at("is also a corporation's id", "trusts", i, "id");
                }
            }
            var outside = request.getOutsidePeople();
            for (int i = 0; i < outside.size(); i++) {
                var id = outside.get(i).getId();
                if (id == null) {
                    continue;
                }
                if (corporations.contains(id.value())) {
                    violations.at("is also a corporation's id", "outsidePeople", i, "id");
                }
                if (trusts.contains(id.value())) {
                    violations.at("is also a trust's id", "outsidePeople", i, "id");
                }
                if (estates.contains(id.value())) {
                    violations.at("is also an estate's id", "outsidePeople", i, "id");
                }
            }
            return violations.none();
        }

        private static Set<String> values(Collection<? extends Id> ids) {
            return ids.stream().map(Id::value).collect(toSet());
        }
    }
}
