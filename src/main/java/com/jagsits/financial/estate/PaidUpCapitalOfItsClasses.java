package com.jagsits.financial.estate;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.validation.Violations;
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
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Where a corporation's wind-up gives its share classes, a holding's or other holding's sharesPaidUpCapital is left
 * out: each class's paid-up capital (s. 89(1) "paid-up capital" (a)) and its holders' shares of it are the wind-up's,
 * which s. 84(2) reduces class by class, so a figure of the holding's own would be a second fact. Reported on the
 * holding's sharesPaidUpCapital.
 */
@Documented
@Constraint(validatedBy = PaidUpCapitalOfItsClasses.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface PaidUpCapitalOfItsClasses {

    String message() default
            "must be left out: the corporation's wind-up gives its share classes, whose paid-up capital is the holders'"
                    + " by their shares (s. 89(1), 84(2))";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<PaidUpCapitalOfItsClasses, SharesAtDeathRequest> {

        @Override
        @SuppressWarnings("ConstantValue")
        @Statute(act = Act.INCOME_TAX_ACT, section = "89(1) \"paid-up capital\"", name = "Paid-up capital")
        public boolean isValid(SharesAtDeathRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getCorporations() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var windUps = new HashMap<CorporationId, WindUpYear>();
            for (var c : request.getCorporations()) {
                if (c != null && c.getId() != null) {
                    c.findWindUp()
                            .filter(w -> w.getShareClasses() != null
                                    && !w.getShareClasses().isEmpty())
                            .ifPresent(w -> windUps.putIfAbsent(c.getId(), w));
                }
            }
            if (windUps.isEmpty()) {
                return true;
            }
            var violations = new Violations(context);
            var holdings =
                    request.getHoldings() == null ? List.<SharesAtDeathCalculator.Holding>of() : request.getHoldings();
            for (int i = 0; i < holdings.size(); i++) {
                var h = holdings.get(i);
                if (h != null && h.getCorporationId() != null && h.getHolderId() != null) {
                    agrees(
                            windUps.get(h.getCorporationId()),
                            h.findSharesPaidUpCapital().orElse(null),
                            violations,
                            context.getDefaultConstraintMessageTemplate(),
                            "holdings",
                            i);
                }
            }
            var others = request.getOtherHoldings() == null
                    ? List.<SharesAtDeathCalculator.OtherHolding>of()
                    : request.getOtherHoldings();
            for (int i = 0; i < others.size(); i++) {
                var o = others.get(i);
                if (o != null && o.getCorporationId() != null) {
                    agrees(
                            windUps.get(o.getCorporationId()),
                            o.findSharesPaidUpCapital().orElse(null),
                            violations,
                            context.getDefaultConstraintMessageTemplate(),
                            "otherHoldings",
                            i);
                }
            }
            return violations.none();
        }

        private static void agrees(
                @Nullable WindUpYear windUp,
                @Nullable Money given,
                Violations violations,
                String message,
                String list,
                int index) {
            if (windUp == null || given == null) {
                return;
            }
            violations.at(message, list, index, "sharesPaidUpCapital");
        }
    }
}
