package com.jagsits.financial.common.validation;

import com.jagsits.financial.common.reference.Calculator;
import com.jagsits.financial.common.reference.Calculators;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorFactory;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.hibernate.validator.HibernateValidator;

/**
 * Test factory for a Bean Validation {@link Validator} without Spring, supporting {@link FromFirstStoredYear} and
 * custom validator factories.
 */
public final class ValidatorTestUtils {

    private ValidatorTestUtils() {}

    public static Validator of(Calculator... calculators) {
        return of(Map.of(), calculators);
    }

    public static Validator of(
            Map<Class<? extends ConstraintValidator<?, ?>>, Supplier<? extends ConstraintValidator<?, ?>>> custom,
            Calculator... calculators) {
        List<Calculator> all = List.of(calculators);
        Calculators lookup = type -> all.stream()
                .filter(type::isInstance)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No test calculator registered for " + type.getName()));
        return Validation.byProvider(HibernateValidator.class)
                .configure()
                .propertyNodeNameProvider(new JsonPropertyNames())
                .constraintValidatorFactory(new Factory(lookup, Map.copyOf(custom)))
                .buildValidatorFactory()
                .getValidator();
    }

    private static final class Factory implements ConstraintValidatorFactory {

        private final Calculators calculators;
        private final Map<Class<? extends ConstraintValidator<?, ?>>, Supplier<? extends ConstraintValidator<?, ?>>>
                custom;

        private Factory(
                Calculators calculators,
                Map<Class<? extends ConstraintValidator<?, ?>>, Supplier<? extends ConstraintValidator<?, ?>>> custom) {
            this.calculators = calculators;
            this.custom = custom;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T extends ConstraintValidator<?, ?>> T getInstance(Class<T> key) {
            var supplier = custom.get(key);
            if (supplier != null) {
                return (T) supplier.get();
            }
            if (key == FromFirstStoredYear.Validator.class) {
                return (T) new FromFirstStoredYear.Validator(calculators);
            }
            try {
                return key.getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Cannot instantiate validator " + key.getName(), e);
            }
        }

        @Override
        public void releaseInstance(ConstraintValidator<?, ?> instance) {}
    }
}
