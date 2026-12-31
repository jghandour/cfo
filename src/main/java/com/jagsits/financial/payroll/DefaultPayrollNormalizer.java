package com.jagsits.financial.payroll;

import com.jagsits.financial.common.validation.ValidatingNormalizer;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Year;

class DefaultPayrollNormalizer extends ValidatingNormalizer<PayrollRequest> implements PayrollNormalizer {

    private final Clock clock;

    DefaultPayrollNormalizer(Validator validator, Clock clock) {
        super(validator);
        this.clock = clock;
    }

    /** Each pay in the first given pay's year (this year's, for none), its age from its birth date where it has none. */
    @Override
    protected PayrollRequest complete(PayrollRequest request) {
        if (request.getEmployees() == null) {
            return request;
        }
        Year year = request.findYear().orElseGet(() -> Year.now(clock));
        return request.toBuilder()
                .employees(request.getEmployees().stream()
                        .map(employee -> employee == null || employee.getPays() == null
                                ? employee
                                : employee.toBuilder()
                                        .pays(employee.getPays().stream()
                                                .map(pay -> pay == null
                                                        ? null
                                                        : pay.withYear(pay.findYear()
                                                                        .orElse(year))
                                                                .withAgeIn(pay.findYear()
                                                                        .orElse(year)))
                                                .toList())
                                        .build())
                        .toList())
                .build();
    }
}
