package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.Violations;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.SharesAtDeathCalculator.SharesAtDeathRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Objects;

/**
 * A holding's fiftyPercentSolutionCapitalDividend is its corporation's s. 83(2) election in the holder's 50% solution,
 * so it isn't given where the corporation's windUp.capitalDividendElected already makes that election for every way,
 * and two holdings of one corporation both taking the 50% solution must name the same amount (s. 84(2),
 * s. 88(2)(b)(iv): one dividend). Reported on the holding's fiftyPercentSolutionCapitalDividend.
 */
@Documented
@Constraint(validatedBy = CapitalDividendElectedOnce.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface CapitalDividendElectedOnce {

    String message() default "must not be given where the corporation's windUp gives capitalDividendElected";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<CapitalDividendElectedOnce, SharesAtDeathRequest> {

        static final String DIFFERENT =
                "must match the other holder's fiftyPercentSolutionCapitalDividend where both take the 50% solution"
                        + " (ITA s. 84(2), 88(2)(b)(iv))";

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getHoldings() == null || request.getCorporations() == null) {
                return true;
            }
            var elected = new HashSet<CorporationId>();
            request.getCorporations().stream()
                    .filter(Objects::nonNull)
                    .filter(c -> c.getId() != null
                            && c.findWindUp()
                                    .flatMap(WindUpYear::findCapitalDividendElected)
                                    .isPresent())
                    .map(CorporateTaxYear::getId)
                    .forEach(elected::add);
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            var fiftyByCorp = new HashMap<CorporationId, Money>();
            var holdings = request.getHoldings();
            for (int i = 0; i < holdings.size(); i++) {
                var holding = holdings.get(i);
                if (holding == null
                        || holding.findFiftyPercentSolutionCapitalDividend().isEmpty()
                        || !request.passesToTheEstate(holding)) {
                    continue;
                }
                if (elected.contains(holding.getCorporationId())) {
                    violations.at(
                            context.getDefaultConstraintMessageTemplate(),
                            "holdings",
                            i,
                            "fiftyPercentSolutionCapitalDividend");
                    continue;
                }
                if (holding.findWay()
                                .filter(w -> w == SharesAtDeath.Way.FIFTY_PERCENT_SOLUTION)
                                .isPresent()
                        && holding.getCorporationId() != null) {
                    Money amount =
                            holding.findFiftyPercentSolutionCapitalDividend().get();
                    Money first = fiftyByCorp.putIfAbsent(holding.getCorporationId(), amount);
                    if (first != null && !first.equals(amount)) {
                        violations.at(DIFFERENT, "holdings", i, "fiftyPercentSolutionCapitalDividend");
                    }
                }
            }
            return violations.none();
        }
    }
}
