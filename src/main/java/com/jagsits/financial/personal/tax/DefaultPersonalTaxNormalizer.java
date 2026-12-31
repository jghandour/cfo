package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNullElse;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidatingNormalizer;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator.MarginalRatesRequest;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Year;

class DefaultPersonalTaxNormalizer extends ValidatingNormalizer<PersonalTaxRequest> implements PersonalTaxNormalizer {

    private final Validator validator;
    private final Clock clock;

    DefaultPersonalTaxNormalizer(Validator validator, Clock clock) {
        super(validator);
        this.validator = validator;
        this.clock = clock;
    }

    @Override
    public MarginalRatesRequest normalize(MarginalRatesRequest request) {
        var completed = request.toBuilder()
                .province(requireNonNullElse(request.province(), Province.DEFAULT))
                .age(requireNonNullElse(request.age(), 60))
                .build();
        InvalidRequestException.throwIfInvalid(validator, completed);
        return completed;
    }

    @Override
    @SuppressWarnings("ConstantValue")
    protected PersonalTaxRequest complete(PersonalTaxRequest request) {
        Year year = request.findYear().orElseGet(() -> Year.now(clock));
        return withAges(request.withYear(year), year)
                .withPrecedingYears(request.getPrecedingYears().stream()
                        .map(py -> py == null
                                ? py
                                : py.findYear().map(y -> withAges(py, y)).orElse(py))
                        .toList());
    }

    @SuppressWarnings("ConstantValue")
    private static PersonalTaxRequest withAges(PersonalTaxRequest request, Year year) {
        return request.withPeople(request.getPeople().stream()
                .map(p -> p == null ? p : p.withAgeIn(year))
                .toList());
    }
}
