package com.jagsits.financial.estate;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.PropertyAtDeathRequest;
import jakarta.validation.Validator;
import java.time.Year;

class DefaultPropertyAtDeathNormalizer extends ValidatingNormalizer<PropertyAtDeathRequest>
        implements PropertyAtDeathNormalizer {

    DefaultPropertyAtDeathNormalizer(Validator validator) {
        super(validator);
    }

    @Override
    @SuppressWarnings("ConstantValue")
    protected PropertyAtDeathRequest complete(PropertyAtDeathRequest request) {
        var maybeYear = request.findYear();
        if (maybeYear.isEmpty()) {
            return request;
        }
        Year year = maybeYear.get();
        var completed = request;
        var spouse = request.findSpouse();
        if (spouse.isPresent()) {
            completed = completed.withSpouse(spouse.get().withAgeIn(year));
        }
        var children = request.getChildrenOrGrandchildren();
        if (children != null && !children.isEmpty()) {
            completed = completed.withChildrenOrGrandchildren(children.stream()
                    .map(child -> child == null ? null : child.withAgeIn(year))
                    .toList());
        }
        return completed;
    }
}
